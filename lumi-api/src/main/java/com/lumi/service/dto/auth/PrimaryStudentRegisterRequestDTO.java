package com.lumi.service.dto.auth;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.lumi.config.Constants;
import jakarta.validation.constraints.*;
import java.time.LocalDate;

public record PrimaryStudentRegisterRequestDTO(
    @NotBlank @Pattern(regexp = Constants.LOGIN_REGEX) @Size(min = 3, max = 50) String username,
    @NotBlank @Size(min = 8, max = 100) String password,
    @NotBlank @Size(max = 50) String firstName,
    @NotBlank @Size(max = 50) String lastName,
    @NotNull @JsonFormat(pattern = "yyyy-MM-dd") LocalDate birthDate,
    @NotNull @Min(1) @Max(5) Integer gradeLevel,
    @Size(max = 255) String schoolName,
    @NotBlank @Size(max = 36) String parentCode,
    @Size(min = 2, max = 10) String langKey
) {}
