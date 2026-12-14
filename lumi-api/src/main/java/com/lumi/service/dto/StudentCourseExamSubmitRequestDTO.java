package com.lumi.service.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StudentCourseExamSubmitRequestDTO {

    @NotNull
    @Min(0)
    private Long rowVersion;
}
