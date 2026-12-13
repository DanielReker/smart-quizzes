package io.github.danielreker.smartquizzes.web.dtos.stats;

import jakarta.annotation.Nullable;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import lombok.extern.jackson.Jacksonized;

import java.math.BigDecimal;
import java.util.UUID;

@Builder
@Jacksonized
public record QuizQuestionStatsDto(

        @NotNull
        UUID questionId,

        @NotNull
        String name,

        @Nullable
        String description,

        @NotNull
        BigDecimal maxScore,

        @Nullable
        BigDecimal averageScore,

        @Nullable
        BigDecimal medianScore,

        @Nullable
        BigDecimal averageScorePercent,

        @Nullable
        BigDecimal medianScorePercent,

        @Nullable
        BigDecimal averageHintsUsedCount,

        @Nullable
        BigDecimal zeroScoreAnswersPercent,

        @Nullable
        BigDecimal maxScoreAnswersPercent

) {
}
