package io.github.danielreker.smartquizzes.web.dtos;

import jakarta.annotation.Nullable;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import lombok.extern.jackson.Jacksonized;

import java.util.List;
import java.util.UUID;

@Builder
@Jacksonized
public record SubmissionsResponse(

        @Nullable
        UUID bestSubmissionId,

        @NotNull
        List<@NotNull @Valid SubmissionResponse> submissions

) {
}
