package io.github.danielreker.smartquizzes.services.question;

import io.github.danielreker.smartquizzes.dao.entities.questions.MultiChoiceQuestionEntity;
import io.github.danielreker.smartquizzes.mappers.ChoiceMapper;
import io.github.danielreker.smartquizzes.mappers.HintMapper;
import io.github.danielreker.smartquizzes.mappers.QuestionMapper;
import io.github.danielreker.smartquizzes.model.QuestionType;
import io.github.danielreker.smartquizzes.web.dtos.questions.MultiChoiceQuestionDto;
import org.springframework.stereotype.Service;

@Service
public class MultiChoiceQuestionService
        extends QuestionService<MultiChoiceQuestionDto> {

    private final ChoiceMapper choiceMapper;

    public MultiChoiceQuestionService(
            HintMapper hintMapper,
            QuestionMapper questionMapper,
            ChoiceMapper choiceMapper
    ) {
        super(hintMapper, questionMapper);
        this.choiceMapper = choiceMapper;
    }

    @Override
    public QuestionType getQuestionType() {
        return QuestionType.MULTI_CHOICE;
    }

    @Override
    public MultiChoiceQuestionEntity buildConcreteQuestion(MultiChoiceQuestionDto questionDto) {
        final MultiChoiceQuestionEntity question = questionMapper.toEntity(questionDto);

        question.setPossibleChoices(questionDto
                .getPossibleChoices()
                .stream()
                .map(choiceMapper::toEntity)
                .peek(choice -> choice.setQuestion(question))
                .toList());

        validateChoicesIsCorrectNotNull(question.getPossibleChoices());

        return question;
    }

}
