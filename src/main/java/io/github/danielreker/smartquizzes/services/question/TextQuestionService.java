package io.github.danielreker.smartquizzes.services.question;

import io.github.danielreker.smartquizzes.dao.entities.questions.TextQuestionEntity;
import io.github.danielreker.smartquizzes.mappers.HintMapper;
import io.github.danielreker.smartquizzes.mappers.QuestionMapper;
import io.github.danielreker.smartquizzes.model.QuestionType;
import io.github.danielreker.smartquizzes.web.dtos.questions.TextQuestionDto;
import org.springframework.stereotype.Service;

@Service
public class TextQuestionService
        extends QuestionService<TextQuestionDto> {

    public TextQuestionService(
            HintMapper hintMapper,
            QuestionMapper questionMapper
    ) {
        super(hintMapper, questionMapper);
    }

    @Override
    public QuestionType getQuestionType() {
        return QuestionType.TEXT;
    }

    @Override
    public TextQuestionEntity buildConcreteQuestion(TextQuestionDto questionDto) {
        return questionMapper.toEntity(questionDto);
    }

}
