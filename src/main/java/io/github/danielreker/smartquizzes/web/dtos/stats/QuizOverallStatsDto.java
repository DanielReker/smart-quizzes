package io.github.danielreker.smartquizzes.web.dtos.stats;

import jakarta.annotation.Nullable;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import lombok.extern.jackson.Jacksonized;

import java.math.BigDecimal;

@Builder
@Jacksonized
public record QuizOverallStatsDto(

        @NotNull
        Long submissionsCount,

        @Nullable
        BigDecimal averageSubmissionsPerUser,

        @Nullable
        BigDecimal medianSubmissionsPerUser

) {
}
