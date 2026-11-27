package com.lumi.service.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

public record AdminInstructorProfileDTO(
    @NotBlank @Size(max = 20) String phoneNumber,
    @NotNull LocalDate birthDate,
    @Size(max = 255) String schoolName,
    @NotNull @Min(1) @Max(9) Integer gradeLevel,
    List<String> subjects,
    @Min(0) Integer yearsOfExperience,
    @Size(max = 5000) String bio
) {}
