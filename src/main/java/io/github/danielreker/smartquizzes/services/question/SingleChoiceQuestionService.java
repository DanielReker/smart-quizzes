package io.github.danielreker.smartquizzes.services.question;

import io.github.danielreker.smartquizzes.dao.entities.questions.SingleChoiceQuestionEntity;
import io.github.danielreker.smartquizzes.mappers.ChoiceMapper;
import io.github.danielreker.smartquizzes.mappers.HintMapper;
import io.github.danielreker.smartquizzes.mappers.QuestionMapper;
import io.github.danielreker.smartquizzes.model.QuestionType;
import io.github.danielreker.smartquizzes.web.dtos.questions.SingleChoiceQuestionDto;
import org.springframework.stereotype.Service;

@Service
public class SingleChoiceQuestionService
        extends QuestionService<SingleChoiceQuestionDto> {

    private final ChoiceMapper choiceMapper;

    public SingleChoiceQuestionService(
            HintMapper hintMapper,
            QuestionMapper questionMapper,
            ChoiceMapper choiceMapper
    ) {
        super(hintMapper, questionMapper);
        this.choiceMapper = choiceMapper;
    }

    @Override
    public QuestionType getQuestionType() {
        return QuestionType.SINGLE_CHOICE;
    }

    @Override
    public SingleChoiceQuestionEntity buildConcreteQuestion(SingleChoiceQuestionDto questionDto) {
        final SingleChoiceQuestionEntity question = questionMapper.toEntity(questionDto);

        question.setPossibleChoices(questionDto
                .getPossibleChoices()
                .stream()
                .map(choiceMapper::toEntity)
                .peek(choice -> choice.setQuestion(question))
                .toList());

        validateChoicesIsCorrectNotNull(question.getPossibleChoices());
        validateCorrectChoicesNumber(question);

        return question;
    }

    private void validateCorrectChoicesNumber(SingleChoiceQuestionEntity questionEntity) {
        final long correctChoicesNumber = questionEntity
                .getPossibleChoices()
                .stream()
                .filter(choice -> Boolean.TRUE.equals(choice.getIsCorrect()))
                .count();

        if (correctChoicesNumber != 1) {
            throw new IllegalArgumentException(
                    getQuestionType().getName() + " question must have exactly 1 correct choice"
            );
        }
    }

}
