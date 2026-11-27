package com.lumi.repository;

import com.lumi.domain.LessonProgress;
import java.util.List;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for the LessonProgress entity.
 */
@SuppressWarnings("unused")
@Repository
public interface LessonProgressRepository extends JpaRepository<LessonProgress, Long>, JpaSpecificationExecutor<LessonProgress> {
    interface EnrollmentProgressCount {
        Long getEnrollmentId();
        Long getStartedLessons();
        Long getCompletedLessons();
    }

    @Query(
        """
        select p.enrollment.id as enrollmentId, count(distinct p.lesson.id) as startedLessons,
            count(distinct case when p.status = 'COMPLETED' then p.lesson.id else null end) as completedLessons
        from LessonProgress p
        where p.enrollment.id in :ids
          and p.lesson.chapter.course = p.enrollment.course
          and p.lesson.status = com.lumi.domain.enumeration.RecordStatus.ACTIVE
        group by p.enrollment.id
        """
    )
    List<EnrollmentProgressCount> countStudentProgress(@Param("ids") List<Long> ids);

    @EntityGraph(attributePaths = { "lesson", "lesson.chapter", "lastPdfMaterial" })
    List<LessonProgress> findByEnrollmentId(Long enrollmentId);
}
