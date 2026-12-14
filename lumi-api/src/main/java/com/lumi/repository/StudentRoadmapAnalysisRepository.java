package com.lumi.repository;

import com.lumi.domain.StudentRoadmapAnalysis;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface StudentRoadmapAnalysisRepository extends JpaRepository<StudentRoadmapAnalysis, Long> {
    List<StudentRoadmapAnalysis> findByStudentIdAndSubjectIdOrderByCreatedAtDescIdDesc(Long studentId, Long subjectId, Pageable pageable);

    List<StudentRoadmapAnalysis> findByStudentIdAndSubjectIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDescIdDesc(
        Long studentId,
        Long subjectId,
        Instant fromInstant,
        Instant toInstant,
        Pageable pageable
    );
}
