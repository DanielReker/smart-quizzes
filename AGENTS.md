# AGENTS.md

AI-assisted quiz generation REST API. Spring Boot 4.1 / Java 25, Gradle, PostgreSQL + pgvector, Spring AI (OpenAI-compatible endpoints), custom stateless bearer-token auth, Flyway, db-scheduler for async scoring.

## Build

- `.\gradlew.bat build`
- No tests for now

## Package layout (base: `io.github.danielreker.smartquizzes`)

- `web` — controllers (package-private classes), `dtos` (request/response), `advices` (exception -> HTTP mapping). Controllers stay thin: validate via `@Valid`, delegate to services, return `ResponseEntity`.
- `services` — all business logic and authorization. Subpackages per domain (`answer`, `question`, `auth`). Question/answer types use abstract generic base classes with a template-method pattern (`getQuestionType()` + abstract concrete methods); follow that pattern when adding a new type.
- `dao` — `entities` (`*Entity`, extend `BaseEntity`) and `repositories` (Spring Data). Entities never leave the service layer; convert via mappers.
- `mappers` — MapStruct interfaces, `componentModel = SPRING`, `unmappedTargetPolicy = ERROR`. New DTO fields must be explicitly mapped or ignored.
- `model` — domain enums, custom exceptions, scoring value objects. No Spring dependencies.
- `config` — Spring `@Configuration` classes only.

## Code style

- Lombok everywhere: `@RequiredArgsConstructor` + `final` fields for DI (never `@Autowired`); `@Value @Builder(toBuilder = true) @Jacksonized` for DTOs; `@Getter/@Setter` on entities.
- DTOs and persistence entities are always separate types. DTOs (`web.dtos`) are immutable (`@Value`/record) and carry the jakarta validation annotations; entities (`dao.entities`, including `@Embeddable` value objects) are mutable and carry no validation annotations. Never reuse an entity or embeddable as a request/response DTO — convert through a mapper (e.g. `FullName` entity <-> `FullNameDto`).
- Declare locals `final`; prefer streams and fluent chaining, breaking chains one method call per line (see `QuizService`).
- Controllers, advices, and mappers' generated impls are internal — keep classes package-private unless a bean must be shared.
- Annotate endpoints with `@Operation(security = { @SecurityRequirement(name = "bearer-key") })`.

## Persistence rules

- Schema changes ONLY via new Flyway migration `src/main/resources/db/migration/V<yyyy.MM.dd.HH.mm>__description.sql`. Never edit existing migrations; Hibernate runs `ddl-auto: validate`.
- Entities: UUIDv7 ids (`UuidCreator.getTimeOrderedEpoch()`), `@Version` optimistic locking, JPA auditing (`@CreatedDate`, `@CreatedBy`), snake_case columns with explicit `columnDefinition` (e.g. `varchar(255)`, `timestamptz`, `numeric(10,3)`).
- Questions and answers use SINGLE_TABLE inheritance with a `dtype` discriminator column; add new variants as subclasses in the matching package.

## Errors & security

- Throw domain exceptions from `model.exceptions` and map them in `ExceptionHandlerControllerAdvice` (404 for `EntityNotFoundException`, 409 for invalid status/validation, 401 for auth). Don't build error responses ad hoc in controllers.
- Authorization lives on service methods via `@PreAuthorize` using `authentication.principal.id` and dedicated `*SecurityService` beans (e.g. `@quizSecurityService.isUserQuizOwner(...)`).

## Async work

- Long-running/background jobs go through db-scheduler: define a `TaskDescriptor` + `Task` bean in `SchedulerTasksConfig`, implement logic in the corresponding service.
