package io.github.danielreker.smartquizzes.web.dtos.stats;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import lombok.extern.jackson.Jacksonized;

import java.util.List;

@Builder
@Jacksonized
public record QuizStatsResponse(

        @NotNull
        List<@NotNull @Valid QuizUserStatsDto> userStats,

        @NotNull
        List<@NotNull @Valid QuizQuestionStatsDto> questionStats,

        @NotNull
        @Valid
        QuizOverallStatsDto overallStats

) {
}
