package com.lumi.service.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StudentLessonPositionRequestDTO {

    @NotNull
    @Pattern(regexp = "PDF|VIDEO")
    private String contentType;

    @Positive
    private Long materialId;

    @Min(1)
    private Integer pageNumber;

    @DecimalMin("0")
    @Digits(integer = 10, fraction = 2)
    private BigDecimal positionSeconds;

    @NotNull
    @Pattern(regexp = "[a-f0-9]{64}")
    private String contentRevision;

    @NotNull
    @Min(0)
    private Long rowVersion;
}
