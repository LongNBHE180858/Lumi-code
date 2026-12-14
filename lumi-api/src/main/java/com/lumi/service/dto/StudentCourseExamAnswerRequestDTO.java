package com.lumi.service.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StudentCourseExamAnswerRequestDTO {

    @NotNull
    @Positive
    private Long questionId;

    @Positive
    private Long optionId;

    @NotNull
    @Min(0)
    private Long rowVersion;
}
