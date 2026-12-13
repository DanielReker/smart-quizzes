package io.github.danielreker.smartquizzes.web.dtos.auth;

import jakarta.annotation.Nullable;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Value
@Builder(toBuilder = true)
@Jacksonized
public class FullNameDto {

    @NotNull
    @NotBlank
    @Size(max = 255)
    String firstName;

    @NotNull
    @NotBlank
    @Size(max = 255)
    String lastName;

    @Nullable
    @Size(max = 255)
    String patronymic;

}
