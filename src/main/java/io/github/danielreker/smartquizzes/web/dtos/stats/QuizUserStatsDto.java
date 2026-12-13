package io.github.danielreker.smartquizzes.web.dtos.stats;

import io.github.danielreker.smartquizzes.web.dtos.auth.FullNameDto;
import jakarta.annotation.Nullable;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import lombok.extern.jackson.Jacksonized;

import java.math.BigDecimal;
import java.util.UUID;

@Builder(toBuilder = true)
@Jacksonized
public record QuizUserStatsDto(

        @NotNull
        UUID userId,

        @Nullable
        FullNameDto fullName,

        @Nullable
        Integer place,

        @NotNull
        Long attemptsCount,

        @Nullable
        UUID bestSubmissionId,

        @Nullable
        BigDecimal totalScore,

        @Nullable
        BigDecimal totalScorePercent,

        @Nullable
        BigDecimal zeroScoreAnswersPercent,

        @Nullable
        BigDecimal maxScoreAnswersPercent,

        @Nullable
        Long hintsUsedCount

) {
}
