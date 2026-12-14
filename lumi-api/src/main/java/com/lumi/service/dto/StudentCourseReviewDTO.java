package com.lumi.service.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// Đánh giá của chính học sinh cho một khóa, kèm điều kiện được đánh giá (GB-45).
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.ALWAYS)
public class StudentCourseReviewDTO implements Serializable {

    private boolean eligible;
    // Lý do chưa được đánh giá; null khi eligible.
    private String reason;
    private BigDecimal progressPercent;
    private BigDecimal requiredPercent;
    private Integer rating;
    private String content;
    private Instant updatedAt;
}
