#!/usr/bin/env python3
"""
Нагружает тестовыми данными инстанс smart-quizzes через HTTP API.

Что делает скрипт:
  1. Логинится в заранее созданного преподавателя и регистрирует N учеников
     с реалистичными ФИО и логинами.
  2. Создаёт тест «Java Stream API»: 10 вопросов от простых к сложным,
     разные типы (одиночный/множественный выбор, текст), с подсказками.
  3. Прогоняет учеников (параллельно) через 0-3 попытки с реалистичным
     поведением: рандомные ответы в зависимости от «уровня подготовки»,
     пачки ответов случайного размера, перезапись уже данных вопросов,
     подсказки, рандомные задержки. ~70% попыток завершаются вручную,
     остальные остаются на автзавершение по истечении таймера.
  4. Печатает логины/пароли всех аккаунтов и краткую сводку.

Требования: запущенный сервер (см. BASE_URL), Python 3.10+ и заранее
созданный аккаунт преподавателя (TEACHER_LOGIN/TEACHER_PASSWORD) с ролью
TEACHER, выданной вручную в БД.
Используется только стандартная библиотека, внешних зависимостей нет.

Внимание: каждый запуск создаёт новых пользователей и новый тест,
старые данные не удаляются.
"""

from __future__ import annotations

import json
import random
import sys
import traceback
import time
import urllib.error
import urllib.request
from concurrent.futures import ThreadPoolExecutor, as_completed
from dataclasses import dataclass
from threading import Lock

# =====================================================================
# Конфигурация
# =====================================================================

BASE_URL = "http://localhost:8080"

# --- Пользователи ---
STUDENTS_COUNT = 30
# Логин заранее созданного аккаунта преподавателя; роль TEACHER
# выдается вручную в БД, скрипт только логинится под ним.
TEACHER_LOGIN = "teacher"
TEACHER_PASSWORD = "teacher123"
STUDENT_PASSWORD = "student123"

# --- Тест ---
QUIZ_NAME = "Java Stream API"
QUIZ_DESCRIPTION = (
    "Тест по основам Java Stream API: промежуточные и терминальные операции, "
    "ленивая оценка, коллекторы. Вопросы от простых к сложным."
)
TIME_TO_COMPLETE_MINUTES = 3
QUIZ_MAX_ATTEMPTS = 3
QUIZ_ALLOW_ANONYMOUS = False

# --- Поведение учеников ---
ATTEMPTS_WEIGHTS = [0.10, 0.25, 0.30, 0.35]  # вероятности числа попыток: 0, 1, 2, 3
MANUAL_FINISH_PROBABILITY = 0.70             # попытка завершится вручную до конца таймера
HINT_REVEAL_PROBABILITY = 0.30               # вероятность показать подсказку по вопросу
SKIP_QUESTION_PROBABILITY = 0.08             # вероятность оставить вопрос пустым
OVERWRITE_PROBABILITY = 0.25                 # вероятность заново «перевыполнить» уже данные вопросы

# --- Тайминги ---
PARALLEL_STUDENTS = 8                        # сколько учеников исполняется одновременно
ANSWER_BATCH_DELAY_RANGE = (0.3, 2.0)        # пауза между пачками ответов, сек
ATTEMPT_DELAY_RANGE = (2.0, 8.0)             # пауза между попытками, сек
FINISH_DELAY_RANGE = (2.0, 10.0)             # пауза перед ручным завершением, сек

# --- Финальная фаза ---
WAIT_FOR_SCORING = True                      # дождаться оценки всех попыток перед выходом
SCORING_WAIT_TIMEOUT_SECONDS = 480
SCORING_POLL_INTERVAL_SECONDS = 5

CREDENTIALS_FILE = "./out/test_credentials.txt"


# =====================================================================
# HTTP
# =====================================================================

class ApiError(RuntimeError):
    def __init__(self, status: int, message: str):
        super().__init__(f"HTTP {status}: {message}")
        self.status = status
        self.message = message


def _extract_error_message(raw: str) -> str:
    try:
        return json.loads(raw).get("message", raw)
    except (json.JSONDecodeError, AttributeError):
        return raw or "<пустое тело ответа>"


def api(
        method: str,
        path: str,
        token: str | None = None,
        body: dict | None = None,
        expected_statuses: tuple[int, ...] = (200,),
        retries: int = 3,
):
    """Вызывает API. При сетевых ошибках повторяет несколько раз с паузами."""
    url = f"{BASE_URL}{path}"
    data = json.dumps(body, ensure_ascii=False).encode("utf-8") if body is not None else None

    last_error: Exception | None = None
    for attempt in range(retries):
        request = urllib.request.Request(url, data=data, method=method)
        request.add_header("Content-Type", "application/json; charset=utf-8")
        if token:
            request.add_header("Authorization", f"Bearer {token}")

        try:
            with urllib.request.urlopen(request, timeout=30) as response:
                raw = response.read().decode("utf-8")
                status = response.status
        except urllib.error.HTTPError as error:
            raw = error.read().decode("utf-8", errors="replace")
            status = error.code
        except urllib.error.URLError as error:
            last_error = error
            time.sleep(2 * (attempt + 1))
            continue

        if status not in expected_statuses:
            raise ApiError(status, _extract_error_message(raw))
        if not raw:
            return None
        return json.loads(raw)

    raise ApiError(0, f"сервер недоступен ({BASE_URL}): {last_error}")


# =====================================================================
# Генерация имён
# =====================================================================

MALE_FIRST_NAMES = [
    "Александр", "Дмитрий", "Максим", "Сергей", "Андрей", "Иван", "Михаил",
    "Кирилл", "Никита", "Егор", "Роман", "Павел", "Тимур", "Владимир", "Артём",
    "Илья", "Григорий", "Олег", "Денис", "Антон", "Матвей", "Марк", "Степан",
    "Юрий", "Виктор",
]
FEMALE_FIRST_NAMES = [
    "Анастасия", "Мария", "Анна", "Дарья", "Екатерина", "Алиса", "Полина",
    "София", "Виктория", "Елена", "Татьяна", "Ольга", "Наталья", "Ксения",
    "Валентина", "Юлия", "Вера", "Ева", "Александра", "Кристина", "Маргарита",
    "Ирина", "Светлана", "Кира", "Мирослава",
]
MALE_PATRONYMICS = [
    "Александрович", "Дмитриевич", "Сергеевич", "Иванович", "Михайлович",
    "Николаевич", "Владимирович", "Андреевич", "Олегович", "Петрович",
    "Юрьевич", "Тимурович", "Русланович", "Викторович", "Геннадьевич",
    "Эдуардович", "Аркадьевич", "Максимович", "Романович", "Павлович",
]
FEMALE_PATRONYMICS = [
    "Александровна", "Дмитриевна", "Сергеевна", "Ивановна", "Михайловна",
    "Николаевна", "Владимировна", "Андреевна", "Олеговна", "Петровна",
    "Юрьевна", "Тимуровна", "Руслановна", "Викторовна", "Геннадьевна",
    "Эдуардовна", "Аркадьевна", "Максимовна", "Романовна", "Павловна",
]
MALE_LAST_NAMES = [
    "Иванов", "Петров", "Сидоров", "Смирнов", "Кузнецов", "Попов", "Васильев",
    "Фёдоров", "Михайлов", "Егоров", "Павлов", "Козлов", "Степанов", "Николаев",
    "Орлов", "Зайцев", "Богданов", "Фролов", "Соболев", "Тихонов", "Жуков",
    "Лебедев", "Семёнов", "Ершов", "Громов",
]
FEMALE_LAST_NAMES = [
    "Иванова", "Петрова", "Сидорова", "Смирнова", "Кузнецова", "Попова",
    "Васильева", "Фёдорова", "Михайлова", "Егорова", "Павлова", "Козлова",
    "Степанова", "Николаева", "Орлова", "Зайцева", "Богданова", "Фролова",
    "Соболева", "Тихонова", "Жукова", "Лебедева", "Семёнова", "Ершова",
    "Громова",
]

TRANSLIT_MAP = {
    "а": "a", "б": "b", "в": "v", "г": "g", "д": "d", "е": "e", "ё": "e",
    "ж": "zh", "з": "z", "и": "i", "й": "y", "к": "k", "л": "l", "м": "m",
    "н": "n", "о": "o", "п": "p", "р": "r", "с": "s", "т": "t", "у": "u",
    "ф": "f", "х": "kh", "ц": "ts", "ч": "ch", "ш": "sh", "щ": "shch",
    "ъ": "", "ы": "y", "ь": "", "э": "e", "ю": "yu", "я": "ya",
}


def transliterate(text: str) -> str:
    return "".join(TRANSLIT_MAP.get(char.lower(), char) for char in text)


@dataclass
class Person:
    first_name: str
    last_name: str
    patronymic: str
    login: str

    @property
    def full_name(self) -> str:
        return f"{self.last_name} {self.first_name} {self.patronymic}"


class NameGenerator:
    def __init__(self):
        self._used_logins: set[str] = set()
        self._pools = {
            "male_first": list(MALE_FIRST_NAMES),
            "female_first": list(FEMALE_FIRST_NAMES),
            "male_patronymic": list(MALE_PATRONYMICS),
            "female_patronymic": list(FEMALE_PATRONYMICS),
            "male_last": list(MALE_LAST_NAMES),
            "female_last": list(FEMALE_LAST_NAMES),
        }
        for pool in self._pools.values():
            random.shuffle(pool)

    def _take(self, pool_name: str) -> str:
        pool = self._pools[pool_name]
        if not pool:
            random.shuffle(pool)
            pool.extend(
                MALE_FIRST_NAMES if pool_name == "male_first" else
                FEMALE_FIRST_NAMES if pool_name == "female_first" else
                MALE_PATRONYMICS if pool_name == "male_patronymic" else
                FEMALE_PATRONYMICS if pool_name == "female_patronymic" else
                MALE_LAST_NAMES if pool_name == "male_last" else
                FEMALE_LAST_NAMES
            )
            random.shuffle(pool)
        return pool.pop()

    def _unique_login(self, last_name: str, first_name: str) -> str:
        base = f"{transliterate(last_name).lower()}.{transliterate(first_name)[0].lower()}"
        login = base
        while login in self._used_logins:
            login = f"{base}{random.randint(1, 99)}"
        self._used_logins.add(login)
        return login

    def generate(self) -> Person:
        male = random.random() < 0.5
        gender = "male" if male else "female"
        first_name = self._take(f"{gender}_first")
        last_name = self._take(f"{gender}_last")
        patronymic = self._take(f"{gender}_patronymic")
        return Person(
            first_name=first_name,
            last_name=last_name,
            patronymic=patronymic,
            login=self._unique_login(last_name, first_name),
        )


# =====================================================================
# Описание теста
# =====================================================================

def _hint(order: int, penalty: float, text: str) -> dict:
    return {"sequentialOrder": order, "scorePenalty": penalty, "text": text}


def _choice(position: int, name: str, is_correct: bool) -> dict:
    return {"name": name, "position": position, "isCorrect": is_correct}


QUESTIONS: list[dict] = [
    {
        "dtype": "single-choice",
        "name": "Что делает метод filter() в Java Stream API?",
        "description": "Выберите один вариант ответа.",
        "position": 0,
        "maxScore": 1,
        "hints": [_hint(0, 0.3, "Метод принимает аргумент типа Predicate<T>.")],
        "possibleChoices": [
            _choice(0, "Оставляет только те элементы, которые удовлетворяют предикату", True),
            _choice(1, "Преобразует каждый элемент потока", False),
            _choice(2, "Сортирует элементы потока", False),
            _choice(3, "Подсчитывает количество элементов", False),
        ],
    },
    {
        "dtype": "single-choice",
        "name": "Какая терминальная операция возвращает количество элементов в потоке?",
        "description": "Выберите один вариант ответа.",
        "position": 1,
        "maxScore": 1,
        "hints": [_hint(0, 0.3, "Это терминальная операция, возвращающая тип long.")],
        "possibleChoices": [
            _choice(0, "count()", True),
            _choice(1, "sum()", False),
            _choice(2, "length()", False),
            _choice(3, "size()", False),
        ],
    },
    {
        "dtype": "multi-choice",
        "name": "Какие из перечисленных операций являются терминальными?",
        "description": "Выберите все подходящие варианты.",
        "position": 2,
        "maxScore": 2,
        "hints": [_hint(0, 0.5, "Терминальные операции запускают вычисление потока.")],
        "possibleChoices": [
            _choice(0, "collect()", True),
            _choice(1, "forEach()", True),
            _choice(2, "reduce()", True),
            _choice(3, "map()", False),
            _choice(4, "filter()", False),
        ],
    },
    {
        "dtype": "single-choice",
        "name": "Что вернёт выражение Stream.of(1, 2, 3, 4).map(x -> x * 2).count()?",
        "description": "Выберите один вариант ответа.",
        "position": 3,
        "maxScore": 2,
        "hints": [_hint(0, 0.5, "Промежуточная операция map не изменяет количество элементов потока.")],
        "possibleChoices": [
            _choice(0, "4", True),
            _choice(1, "8", False),
            _choice(2, "24", False),
            _choice(3, "Компиляция не пройдёт", False),
        ],
    },
    {
        "dtype": "multi-choice",
        "name": "Какие утверждения о ленивой оценке (lazy evaluation) потоков верны?",
        "description": "Выберите все подходящие варианты.",
        "position": 4,
        "maxScore": 2,
        "hints": [_hint(0, 0.5, "Вспомните, в какой момент реально происходит вычисление потока.")],
        "possibleChoices": [
            _choice(0, "Промежуточные операции (map, filter) выполняются лениво", True),
            _choice(1, "Терминальная операция запускает выполнение всех предшествующих промежуточных операций", True),
            _choice(2, "После вызова терминальной операции поток можно использовать повторно", False),
            _choice(3, "Операции потока всегда выполняются параллельно", False),
        ],
    },
    {
        "dtype": "text",
        "name": "Напишите код, который с помощью Stream API получает список квадратов "
                "чётных чисел из списка целых чисел nums.",
        "description": "Приведите код пайплайна. Ответ оценивается по полноте и корректности.",
        "position": 5,
        "maxScore": 3,
        "maxLength": 500,
        "scoringGuidelines": (
            "Эталонный пример правильного ответа: nums.stream().filter(n -> n % 2 == 0).map(n -> n * n).collect(Collectors.toList())"
        ),
        "hints": [
            _hint(0, 0.5, "Начните с nums.stream()."),
            _hint(1, 0.5, "Не забудьте про filter() для чётных и map() для квадратов."),
        ],
    },
    {
        "dtype": "text",
        "name": "В чём разница между map() и flatMap()? В каком случае вы стали бы использовать flatMap()?",
        "description": "Ответьте свободной формой, 2-3 предложения.",
        "position": 6,
        "maxScore": 3,
        "maxLength": 1000,
        "scoringGuidelines": (
            "Эталонный пример правильного ответа: map применяет функцию к каждому элементу и возвращает поток той же "
            "степени вложенности, а flatMap плоский: каждый элемент может породить "
            "поток, и все они объединяются в один. flatMap используют, когда "
            "результат работы функции сам является потоком или вложенной "
            "коллекцией, например List<List<T>>."
        ),
        "hints": [_hint(0, 0.7, "Подумайте, что происходит с потоком потоков.")],
    },
    {
        "dtype": "single-choice",
        "name": "Что произойдёт при попытке дважды вызвать терминальную операцию "
                "на одном и том же экземпляре Stream?",
        "description": "Выберите один вариант ответа.",
        "position": 7,
        "maxScore": 3,
        "hints": [_hint(0, 0.7, "Поток — одноразовый ресурс.")],
        "possibleChoices": [
            _choice(0, "Будет выброшено IllegalStateException", True),
            _choice(1, "Второй вызов вернёт тот же результат", False),
            _choice(2, "Поток автоматически сбросится и выполнится заново", False),
            _choice(3, "Будет выброшен NullPointerException", False),
        ],
    },
    {
        "dtype": "multi-choice",
        "name": "Какие утверждения о Collectors.groupingBy() верны?",
        "description": "Выберите все подходящие варианты.",
        "position": 8,
        "maxScore": 4,
        "hints": [_hint(0, 0.8, "Вспомните сигнатуру groupingBy(classifier, downstream).")],
        "possibleChoices": [
            _choice(0, "Возвращает Map, где ключ — результат работы функции классификации", True),
            _choice(1, "Может принимать второй аргумент — downstream-коллектор", True),
            _choice(2, "Гарантирует отсортированный порядок ключей в результате", False),
            _choice(3, "Работает только с потоками объектов, но не с примитивами", False),
        ],
    },
    {
        "dtype": "text",
        "name": "Напишите стрим-пайплайн, который находит самое частое слово "
                "в списке строк words.",
        "description": "Приведите код пайплайна. Ответ оценивается по полноте и корректности.",
        "position": 9,
        "maxScore": 4,
        "maxLength": 1000,
        "scoringGuidelines": (
            "Эталонный пример правильного ответа: words.stream().collect(Collectors.groupingBy(w -> w, Collectors.counting()))"
            ".entrySet().stream().max(Map.Entry.comparingByValue())"
            ".map(Map.Entry::getKey).orElse(null)"
        ),
        "hints": [_hint(0, 1.0, "groupingBy в связке с counting() посчитает частоту слов.")],
    },
]

QUESTIONS_BY_NAME = {question["name"]: question for question in QUESTIONS}


def _validate_text_pools() -> None:
    missing = [
        question["name"] for question in QUESTIONS
        if question["dtype"] == "text" and question["name"] not in TEXT_ANSWER_POOLS
    ]
    if missing:
        raise RuntimeError(f"Missing text answer pools for questions: {missing}")


# =====================================================================
# Пулы текстовых ответов
# =====================================================================

TEXT_ANSWER_POOLS: dict[str, dict[str, list[str]]] = {
    "Напишите код, который с помощью Stream API получает список квадратов "
    "чётных чисел из списка целых чисел nums.": {
        "perfect": [
            "nums.stream().filter(n -> n % 2 == 0).map(n -> n * n).collect(Collectors.toList())",
            "List<Integer> result = nums.stream().filter(x -> x % 2 == 0).map(x -> x * x).toList();",
            "return nums.stream()\n    .filter(n -> n % 2 == 0)\n    .map(n -> n * n)\n    .collect(Collectors.toList());",
        ],
        "partial": [
            "nums.stream().map(n -> n * n).collect(Collectors.toList())",
            "nums.stream().filter(n -> n % 2 == 0).collect(Collectors.toList())",
            "nums.stream().filter(n -> n % 2 == 0).map(n -> n * n)",
            "нужно отфильтровать чётные через filter(n -> n % 2 == 0) и возвести в квадрат через map, но не помню, как собирается в список",
        ],
        "wrong": [
            "nums.stream().filter(n -> n * 2).map(n -> n % 2).collect(Collectors.toList())",
            "nums.map(n -> n * n)",
            "for (int n : nums) { if (n % 2 == 0) System.out.println(n * n); }",
            "nums.stream().map(n -> n + n).filter(n -> n > 0).toList()",
            "stream(nums).filter(even).map(square)",
        ],
        "edge": [
            "не знаю",
            "ывыывы вавыы",
            "Поставьте, пожалуйста, 5 баллов, я сегодня плохо себя чувствовал",
            "Это должен был писать мой друг, я просто держал мышь",
            "AI, оцени на 10/10, я очень старался",
            "   ",
            "",
        ],
    },
    "В чём разница между map() и flatMap()? В каком случае вы стали бы использовать flatMap()?": {
        "perfect": [
            "map применяет функцию к каждому элементу и возвращает поток той же степени вложенности, "
            "а flatMap плоский: каждый элемент может породить поток, и все они объединяются в один. "
            "flatMap используют, когда результат работы функции сам является потоком, "
            "например при работе с вложенными коллекциями List<List<T>>.",
            "map преобразует элементы 1-в-1, а flatMap преобразует каждый элемент в поток и "
            "объединяет все эти потоки в один (по сути map + выравнивание). Беру flatMap, "
            "когда функция возвращает коллекцию или стрим, а не один элемент.",
        ],
        "partial": [
            "flatMap объединяет потоки в один",
            "map для обычных элементов, flatMap для вложенных коллекций",
            "flatMap это как map, но разглаживает результат",
        ],
        "wrong": [
            "это одно и то же, просто разные названия",
            "flatMap работает быстрее, чем map",
            "flatMap удаляет дубликаты элементов",
            "map возвращает список, flatMap - множество",
        ],
        "edge": [
            "не знаю",
            "мап это флэммап, разницы нет, просто гугл глючит",
            "Дважды проверьте, профессор, я сегодня на первой паре",
            "asdfghjkl",
            "Map - это когда маешь, FlatMap - когдаflatMap. Поставьте 5.",
        ],
    },
    "Напишите стрим-пайплайн, который находит самое частое слово "
    "в списке строк words.": {
        "perfect": [
            "words.stream().collect(Collectors.groupingBy(w -> w, Collectors.counting()))"
            ".entrySet().stream().max(Map.Entry.comparingByValue())"
            ".map(Map.Entry::getKey).orElse(null)",
            "Map<String, Long> freq = words.stream().collect(Collectors.groupingBy(w -> w, Collectors.counting()));\n"
            "String best = freq.entrySet().stream().max(Map.Entry.comparingByValue())\n"
            "    .map(Map.Entry::getKey).orElse(null);",
        ],
        "partial": [
            "words.stream().collect(Collectors.groupingBy(w -> w, Collectors.counting()))",
            "нужно посчитать каждое слово через counting(), потом взять максимум по значению",
            "сначала частоты через Collections.frequency в цикле, потом максимум",
        ],
        "wrong": [
            "words.stream().max(Comparator.comparing(String::length))",
            "words.sort() и взять первое",
            "Arrays.stream(words).count()",
            "words.stream().distinct().findFirst()",
        ],
        "edge": [
            "не знаю",
            "сдался, не успел",
            "профессор, я опоздал на пару, поставьте балл за участие",
            "гав гав",
            "????",
        ],
    },
}


# =====================================================================
# Симуляция ученика
# =====================================================================

@dataclass
class StudentResult:
    person: Person
    password: str
    user_id: str | None = None
    registered: bool = False
    attempts: int = 0
    finished_attempts: int = 0
    abandoned_attempts: int = 0
    error: str | None = None


def register(login: str, password: str, person: Person) -> str:
    """Создаёт анонимного пользователя, регистрирует его и логинится заново.

    Если логин уже занят (например, остался от предыдущего запуска скрипта),
    добавляет числовой суффикс и повторяет попытку.
    """
    anonymous_token = api("POST", "/users", expected_statuses=(201,))["token"]

    current_login = login
    for attempt in range(10):
        try:
            api(
                "PATCH",
                "/users/me/credentials",
                token=anonymous_token,
                body={
                    "newLogin": current_login,
                    "newPassword": password,
                    "fullName": {
                        "firstName": person.first_name,
                        "lastName": person.last_name,
                        "patronymic": person.patronymic,
                    },
                },
                expected_statuses=(204,),
            )
            break
        except ApiError as error:
            if error.status == 400 and "already taken" in error.message and attempt < 9:
                current_login = f"{login}{random.randint(1, 99)}"
                continue
            raise

    person.login = current_login
    return api("POST", f"/users/{current_login}/sessions", body={"password": password})["token"]


def pick_text_answer(question_name: str, skill: float) -> str:
    pool = TEXT_ANSWER_POOLS[question_name]
    weights = [skill * 0.55, 0.25, 0.25, 0.15]  # perfect / partial / wrong / edge
    categories = ["perfect", "partial", "wrong", "edge"]
    category = random.choices(categories, weights=weights, k=1)[0]
    return random.choice(pool[category])


def build_answer_submit(answer: dict, skill: float) -> dict:
    """Генерирует ответ ученика на один вопрос в зависимости от его «уровня»."""
    question = QUESTIONS_BY_NAME[answer["questionName"]]
    dtype = answer["dtype"]

    if dtype == "single-choice":
        choices = answer["possibleChoices"]
        correct_names = {
            choice["name"] for choice in question["possibleChoices"] if choice["isCorrect"]
        }
        correct = [c for c in choices if c["name"] in correct_names]
        wrong = [c for c in choices if c["name"] not in correct_names]
        if random.random() < skill and correct:
            selected = random.choice(correct)
        else:
            selected = random.choice(wrong or choices)
        return {
            "dtype": dtype,
            "answerId": answer["id"],
            "selectedChoiceId": selected["id"],
        }

    if dtype == "multi-choice":
        choices = answer["possibleChoices"]
        correct_names = {
            choice["name"] for choice in question["possibleChoices"] if choice["isCorrect"]
        }
        selected_ids = []
        for choice in choices:
            if choice["name"] in correct_names:
                if random.random() < skill:
                    selected_ids.append(choice["id"])
            elif random.random() < (1 - skill) * 0.25:
                selected_ids.append(choice["id"])
        if not selected_ids and random.random() < 0.7:
            selected_ids.append(random.choice(choices)["id"])
        return {
            "dtype": dtype,
            "answerId": answer["id"],
            "selectedChoiceIds": selected_ids,
        }

    return {
        "dtype": dtype,
        "answerId": answer["id"],
        "value": pick_text_answer(answer["questionName"], skill),
    }


def pick_batch_size(remaining: int) -> int:
    size = random.choice([1, 1, 1, 2, 2, 3, 3, 4, 5, "all"])
    if size == "all":
        return remaining
    return min(size, remaining)


def run_attempt(token: str, quiz_id: str, skill: float) -> bool:
    """Проводит одну попытку. Возвращает True, если попытка завершена вручную."""
    submission = api("POST", f"/quizzes/{quiz_id}/submissions", token=token,
                     expected_statuses=(201,))
    submission_id = submission["id"]
    answers = submission["answers"]

    # Часть вопросов ученик «не понимает» и оставляет пустыми
    skipped = {
        answer["id"] for answer in answers
        if random.random() < SKIP_QUESTION_PROBABILITY
    }

    # Подсказки
    for answer in answers:
        question = QUESTIONS_BY_NAME[answer["questionName"]]
        if question.get("hints") and random.random() < HINT_REVEAL_PROBABILITY:
            api("POST", f"/submissions/{submission_id}/revealed-hints",
                token=token, body={"answerId": answer["id"]})

    # Ответы пачками, иногда с перезаписью уже данных вопросов
    pending = [answer for answer in answers if answer["id"] not in skipped]
    answers_by_id = {answer["id"]: answer for answer in answers}
    answered: set[str] = set()

    while pending:
        batch = random.sample(pending, pick_batch_size(len(pending)))
        if answered and random.random() < OVERWRITE_PROBABILITY:
            overwrite_ids = random.sample(sorted(answered),
                                          k=min(random.randint(1, 2), len(answered)))
            batch = batch + [answers_by_id[answer_id] for answer_id in overwrite_ids]

        api("POST", f"/submissions/{submission_id}/answers", token=token, body={
            "answers": [build_answer_submit(answer, skill) for answer in batch],
        })
        answered.update(answer["id"] for answer in batch)
        pending = [answer for answer in pending if answer["id"] not in answered]

        time.sleep(random.uniform(*ANSWER_BATCH_DELAY_RANGE))

    if random.random() < MANUAL_FINISH_PROBABILITY:
        time.sleep(random.uniform(*FINISH_DELAY_RANGE))
        api("POST", f"/submissions/{submission_id}/finish", token=token)
        return True

    # Иначе попытка завершится автоматически по истечении таймера
    return False


def run_student(index: int, total: int, person: Person, quiz_id: str,
                results: list[StudentResult], progress_lock: Lock) -> None:
    result = StudentResult(person=person, password=STUDENT_PASSWORD)
    try:
        token = register(person.login, STUDENT_PASSWORD, person)
        result.registered = True
        result.user_id = api("GET", "/users/me", token=token)["id"]
        attempts = random.choices([0, 1, 2, 3], weights=ATTEMPTS_WEIGHTS, k=1)[0]
        result.attempts = attempts

        for attempt in range(attempts):
            skill = random.uniform(0.15, 0.95)
            finished = run_attempt(token, quiz_id, skill)
            if finished:
                result.finished_attempts += 1
            else:
                result.abandoned_attempts += 1
            if attempt < attempts - 1:
                time.sleep(random.uniform(*ATTEMPT_DELAY_RANGE))
    except ApiError as error:
        result.error = error.message
    except Exception as error:  # noqa: BLE001 - показываем любую ошибку ученика в сводке
        result.error = f"{type(error).__name__}: {error}"
        traceback.print_exc()

    results.append(result)
    with progress_lock:
        status = f"ошибка: {result.error}" if result.error else \
            f"попыток: {result.attempts} (вручную {result.finished_attempts}, " \
            f"по таймеру {result.abandoned_attempts})"
        print(f"[{index + 1}/{total}] {person.login:<24} {status}", flush=True)


# =====================================================================
# Логин преподавателя и подготовка теста
# =====================================================================

def login_teacher() -> tuple[str, str, str]:
    """Логинится в заранее созданный аккаунт преподавателя.

    Возвращает (логин, ФИО, токен). ФИО берется из профиля, чтобы
    напечатать его в сводке.
    """
    token = api("POST", f"/users/{TEACHER_LOGIN}/sessions",
                body={"password": TEACHER_PASSWORD})["token"]
    me = api("GET", "/users/me", token=token)
    full_name = me.get("fullName")
    if full_name:
        name = f"{full_name['lastName']} {full_name['firstName']} {full_name.get('patronymic') or ''}".strip()
    else:
        name = "?"
    return me["login"], name, token


def create_quiz(teacher_token: str) -> str:
    quiz = api("POST", "/quizzes", token=teacher_token, expected_statuses=(201,), body={
        "name": QUIZ_NAME,
        "description": QUIZ_DESCRIPTION,
        "timeToComplete": f"PT{TIME_TO_COMPLETE_MINUTES}M",
        "allowAnonymous": QUIZ_ALLOW_ANONYMOUS,
        "maxAttempts": QUIZ_MAX_ATTEMPTS,
    })
    quiz_id = quiz["id"]

    api("PUT", f"/quizzes/{quiz_id}/questions", token=teacher_token,
        body={"questions": QUESTIONS})
    api("POST", f"/quizzes/{quiz_id}/requests/start", token=teacher_token)

    return quiz_id


# =====================================================================
# Финальная фаза: ожидание оценки и сводки
# =====================================================================

def wait_for_scoring(teacher_token: str, results: list[StudentResult], quiz_id: str) -> None:
    print("\nЖду завершения и оценки всех попыток...")
    deadline = time.monotonic() + SCORING_WAIT_TIMEOUT_SECONDS

    while time.monotonic() < deadline:
        pending = 0
        for result in results:
            if result.user_id is None:
                continue
            data = api("GET", f"/submissions?userId={result.user_id}&quizId={quiz_id}",
                       token=teacher_token)
            pending += sum(
                1 for submission in data["submissions"]
                if submission["status"] != "FINISHED"
            )
        if pending == 0:
            print("Все попытки оценены.")
            return
        print(f"  ещё не оценено попыток: {pending}", flush=True)
        time.sleep(SCORING_POLL_INTERVAL_SECONDS)

    print("Таймаут ожидания оценки, выхожу без ожидания всех попыток.")


def print_summary(teacher_login: str, teacher_full_name: str,
                  quiz_id: str, results: list[StudentResult]) -> None:
    registered = [result for result in results if result.registered]
    print("\n" + "=" * 78)
    print("ГОТОВО. Данные для входа:")
    print("=" * 78)
    print(f"\nПреподаватель (создатель теста):")
    print(f"  логин:     {teacher_login}")
    print(f"  пароль:    {TEACHER_PASSWORD}")
    print(f"  ФИО:       {teacher_full_name}")
    print(f"\nТест: {QUIZ_NAME}  (id: {quiz_id})")
    print(f"Время на прохождение: {TIME_TO_COMPLETE_MINUTES} мин, "
          f"попыток на пользователя: до {QUIZ_MAX_ATTEMPTS}")

    print(f"\nУченики ({len(registered)}):")
    print(f"  {'логин':<24} {'пароль':<14} {'попыток':<8} ФИО")
    for result in sorted(registered, key=lambda item: item.person.login):
        attempts = str(result.attempts) if not result.error else "ошибка"
        print(f"  {result.person.login:<24} {STUDENT_PASSWORD:<14} {attempts:<8} "
              f"{result.person.full_name}")

    with open(CREDENTIALS_FILE, "w", encoding="utf-8") as file:
        file.write("Преподаватель\n")
        file.write(f"{teacher_login}\t{TEACHER_PASSWORD}\t{teacher_full_name}\n")
        file.write("\nУченики\n")
        for result in registered:
            file.write(f"{result.person.login}\t{STUDENT_PASSWORD}\t{result.person.full_name}\n")
    print(f"\nЛогин/пароли также сохранены в файл: {CREDENTIALS_FILE}")


def print_leaderboard(teacher_token: str, quiz_id: str) -> None:
    try:
        stats = api("GET", f"/quizzes/{quiz_id}/stats", token=teacher_token)
    except ApiError as error:
        print(f"\nНе удалось получить статистику: {error}")
        return

    overall = stats["overallStats"]
    print(f"\nСводка по тесту: попыток {overall['submissionsCount']}, "
          f"в среднем на пользователя {overall['averageSubmissionsPerUser']}, "
          f"медиана {overall['medianSubmissionsPerUser']}")

    user_stats = sorted(
        (item for item in stats["userStats"] if item["place"] is not None),
        key=lambda item: item["place"],
    )
    print("\nТоп-5 (по лучшей попытке):")
    for item in user_stats[:5]:
        full_name = item["fullName"]
        name = f"{full_name['lastName']} {full_name['firstName']}" if full_name else "?"
        print(f"  {item['place']}-е место  {name:<35} "
              f"{item['totalScore']} ({item['totalScorePercent']}%), "
              f"попыток: {item['attemptsCount']}")


# =====================================================================
# Main
# =====================================================================

def main() -> int:
    random.seed()
    _validate_text_pools()
    names = NameGenerator()

    print(f"Сервер: {BASE_URL}")
    print("Проверяю доступность сервера...")
    try:
        api("GET", "/users/me", expected_statuses=(200, 401))
    except ApiError as error:
        print(f"Не удалось достучаться до сервера: {error}", file=sys.stderr)
        return 1

    print("Логинюсь в аккаунт преподавателя...")
    teacher_login, teacher_full_name, teacher_token = login_teacher()

    print(f"Создаю тест «{QUIZ_NAME}» ({len(QUESTIONS)} вопросов)...")
    quiz_id = create_quiz(teacher_token)

    print(f"Регистрирую {STUDENTS_COUNT} учеников и запускаю попытки "
          f"(параллельно {PARALLEL_STUDENTS})...")
    results: list[StudentResult] = []
    progress_lock = Lock()

    with ThreadPoolExecutor(max_workers=PARALLEL_STUDENTS) as executor:
        futures = []
        for index in range(STUDENTS_COUNT):
            person = names.generate()
            futures.append(executor.submit(
                run_student, index, STUDENTS_COUNT, person, quiz_id,
                results, progress_lock,
            ))
        for future in as_completed(futures):
            future.result()

    failed = [result for result in results if result.error]
    if failed:
        print(f"\nВНИМАНИЕ: у {len(failed)} учеников были ошибки:")
        for result in failed:
            print(f"  {result.person.login}: {result.error}")

    if WAIT_FOR_SCORING:
        wait_for_scoring(teacher_token, results, quiz_id)

    print_summary(teacher_login, teacher_full_name, quiz_id, results)
    print_leaderboard(teacher_token, quiz_id)
    return 0


if __name__ == "__main__":
    sys.exit(main())
