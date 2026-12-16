package io.github.danielreker.smartquizzes.dao.repositories;

import io.github.danielreker.smartquizzes.dao.entities.quiz.QuizEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface QuizRepository
        extends JpaRepository<QuizEntity, UUID> {

    boolean existsByIdAndOwnerId(UUID quizId, UUID userId);

    List<QuizEntity> findByOwnerId(UUID id);

    @Query("""
            SELECT q
            FROM QuizEntity q
                JOIN q.submissions s
            WHERE s.owner.id = :ownerId
            GROUP BY q
            ORDER BY max(s.startedAt) DESC
            """)
    List<QuizEntity> findSubmittedByOwnerId(UUID ownerId);
}
