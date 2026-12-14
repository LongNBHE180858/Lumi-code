package com.lumi.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.io.Serial;
import java.io.Serializable;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

/**
 * Lưu lịch sử kết quả phân tích điểm mạnh/yếu và lộ trình học tập của học sinh.
 */
@Getter
@Setter
@Entity
@Table(name = "student_roadmap_analyses")
public class StudentRoadmapAnalysis implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "sequenceGenerator")
    @SequenceGenerator(name = "sequenceGenerator")
    @Column(name = "id")
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @NotNull
    @JoinColumn(name = "student_id", nullable = false)
    private User student;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @NotNull
    @JoinColumn(name = "requested_by_id", nullable = false)
    private User requestedBy;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @NotNull
    @JoinColumn(name = "subject_id", nullable = false)
    private Subject subject;

    @Column(name = "grade_level")
    private Integer gradeLevel;

    @NotNull
    @Size(max = 255)
    @Column(name = "scope_title", length = 255, nullable = false)
    private String scopeTitle;

    @NotNull
    @Column(name = "ai_powered", nullable = false)
    private boolean aiPowered;

    @Size(max = 100)
    @Column(name = "model_name", length = 100)
    private String modelName;

    @NotNull
    @Column(name = "overall_summary", nullable = false, columnDefinition = "text")
    private String overallSummary;

    @NotNull
    @Column(name = "result_json", nullable = false, columnDefinition = "text")
    private String resultJson;

    @NotNull
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof StudentRoadmapAnalysis other)) return false;
        return id != null && id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
