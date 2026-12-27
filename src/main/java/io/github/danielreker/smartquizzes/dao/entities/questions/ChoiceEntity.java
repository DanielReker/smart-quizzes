package io.github.danielreker.smartquizzes.dao.entities.questions;

import io.github.danielreker.smartquizzes.dao.entities.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.Length;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(
        name = "choice",
        indexes = @Index(name = "idx_choice_question_id", columnList = "question_id")
)
public class ChoiceEntity extends BaseEntity {

    @ManyToOne(optional = false)
    @JoinColumn(name = "question_id", nullable = false)
    private QuestionEntity question;

    @Column(name = "value", columnDefinition = "text", length = Length.LONG32, nullable = false)
    private String value;

    @Column(name = "position", columnDefinition = "int4", nullable = false)
    private Integer position;

    @Column(name = "is_correct", columnDefinition = "boolean", nullable = false)
    private Boolean isCorrect;

}
