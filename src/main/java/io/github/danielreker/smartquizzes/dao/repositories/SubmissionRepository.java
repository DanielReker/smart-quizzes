package io.github.danielreker.smartquizzes.dao.repositories;

import io.github.danielreker.smartquizzes.dao.entities.submission.SubmissionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SubmissionRepository
        extends JpaRepository<SubmissionEntity, UUID> {

    Long countByOwnerIdAndQuizId(UUID userId, UUID quizId);

    boolean existsByIdAndOwnerId(UUID id, UUID ownerId);

    boolean existsByIdAndQuizOwnerId(UUID id, UUID ownerId);

    List<SubmissionEntity> findByQuizIdOrderByStartedAtAsc(UUID quizId);

    List<SubmissionEntity> findByOwnerIdAndQuizIdOrderByStartedAtAsc(UUID ownerId, UUID quizId);

}
