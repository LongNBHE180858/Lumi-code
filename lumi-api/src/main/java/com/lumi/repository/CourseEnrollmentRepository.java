package com.lumi.repository;

import com.lumi.domain.CourseEnrollment;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for the CourseEnrollment entity.
 */
@Repository
public interface CourseEnrollmentRepository extends JpaRepository<CourseEnrollment, Long>, JpaSpecificationExecutor<CourseEnrollment> {
    @Query("select courseEnrollment from CourseEnrollment courseEnrollment where courseEnrollment.student.login = ?#{authentication.name}")
    List<CourseEnrollment> findByStudentIsCurrentUser();

    default Optional<CourseEnrollment> findOneWithEagerRelationships(Long id) {
        return this.findOneWithToOneRelationships(id);
    }

    default List<CourseEnrollment> findAllWithEagerRelationships() {
        return this.findAllWithToOneRelationships();
    }

    default Page<CourseEnrollment> findAllWithEagerRelationships(Pageable pageable) {
        return this.findAllWithToOneRelationships(pageable);
    }

    @Query(
        value = "select courseEnrollment from CourseEnrollment courseEnrollment left join fetch courseEnrollment.student left join fetch courseEnrollment.course",
        countQuery = "select count(courseEnrollment) from CourseEnrollment courseEnrollment"
    )
    Page<CourseEnrollment> findAllWithToOneRelationships(Pageable pageable);

    @Query(
        "select courseEnrollment from CourseEnrollment courseEnrollment left join fetch courseEnrollment.student left join fetch courseEnrollment.course"
    )
    List<CourseEnrollment> findAllWithToOneRelationships();

    @Query(
        "select courseEnrollment from CourseEnrollment courseEnrollment left join fetch courseEnrollment.student left join fetch courseEnrollment.course where courseEnrollment.id =:id"
    )
    Optional<CourseEnrollment> findOneWithToOneRelationships(@Param("id") Long id);

    @Query("select count(distinct c.course.id) from CourseEnrollment c where c.student.id = :studentId")
    long countDistinctCourseByStudentId(@Param("studentId") Long studentId);

    boolean existsByStudentIdAndCourseId(Long studentId, Long courseId);
    Optional<CourseEnrollment> findByStudentIdAndCourseId(Long studentId, Long courseId);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from CourseEnrollment e where e.student.id = :studentId and e.course.id = :courseId")
    Optional<CourseEnrollment> findForLearningUpdate(@Param("studentId") Long studentId, @Param("courseId") Long courseId);

    // Same rules as getLearningStatus: only current ACTIVE lessons count; an empty course is NOT_STARTED.
    String STUDENT_COURSE_FILTERS = """
    where e.student.id = :studentId
      and (:keyword = '' or locate(lower(:keyword), lower(e.course.title)) > 0)
      and (:subjectId is null or e.course.subject.id = :subjectId)
      and (:gradeId is null or e.course.grade.id = :gradeId)
      and (:learningStatus is null or
        (case
          when not exists (select l.id from Lesson l where l.chapter.course = e.course
            and l.status = com.lumi.domain.enumeration.RecordStatus.ACTIVE) then 'NOT_STARTED'
          when not exists (select l.id from Lesson l where l.chapter.course = e.course
            and l.status = com.lumi.domain.enumeration.RecordStatus.ACTIVE
            and not exists (select p.id from LessonProgress p where p.enrollment = e
              and p.lesson = l and p.status = 'COMPLETED')) then 'COMPLETED'
          when exists (select p.id from LessonProgress p where p.enrollment = e
            and p.lesson.chapter.course = e.course
            and p.lesson.status = com.lumi.domain.enumeration.RecordStatus.ACTIVE)
            or exists (select l.id from Lesson l where l.id = e.lastAccessedLesson.id
              and l.chapter.course = e.course
              and l.status = com.lumi.domain.enumeration.RecordStatus.ACTIVE) then 'IN_PROGRESS'
          else 'NOT_STARTED'
        end) = :learningStatus)
    """;

    @EntityGraph(
        attributePaths = {
            "course",
            "course.subject",
            "course.grade",
            "course.author",
            "lastAccessedLesson",
            "lastAccessedLesson.chapter",
            "lastAccessedLesson.chapter.course",
        }
    )
    @Query(
        value = "select e from CourseEnrollment e " + STUDENT_COURSE_FILTERS + " order by e.enrolledAt desc nulls last, e.id desc",
        countQuery = "select count(e) from CourseEnrollment e " + STUDENT_COURSE_FILTERS
    )
    Page<CourseEnrollment> findStudentCourses(
        @Param("studentId") Long studentId,
        @Param("keyword") String keyword,
        @Param("subjectId") Long subjectId,
        @Param("gradeId") Long gradeId,
        @Param("learningStatus") String learningStatus,
        Pageable pageable
    );
}
