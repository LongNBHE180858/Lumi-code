package com.lumi.service.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.*;

/** Saved lesson progress shared by lesson details and position updates. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.ALWAYS)
public class StudentLessonProgressDTO {

    private String status;
    private Instant completedAt;
    private Instant lastAccessedAt;
    private Long rowVersion;
    private String lastContentType;
    private BigDecimal videoPositionSeconds;
    private PdfPosition pdfPosition;

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class PdfPosition {

        private Long materialId;
        private Integer pageNumber;
    }
}
