package com.lumi.repository;

import com.lumi.domain.ExamAttempt;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for the ExamAttempt entity.
 */
@Repository
public interface ExamAttemptRepository extends JpaRepository<ExamAttempt, Long>, JpaSpecificationExecutor<ExamAttempt> {
    List<ExamAttempt> findByExamIdAndStudentIdOrderByStartTimeDesc(Long examId, Long studentId);

    List<ExamAttempt> findByExamIdInAndStudentIdOrderByStartTimeDesc(Collection<Long> examIds, Long studentId);

    List<ExamAttempt> findByExamIdOrderByStartTimeDesc(Long examId);

    @Query(
        "select a from ExamAttempt a join fetch a.exam e left join fetch e.studyClass where a.student.id in :studentIds order by a.startTime desc"
    )
    List<ExamAttempt> findByStudentIdInWithExamAndClass(@Param("studentIds") Collection<Long> studentIds);

    @Query(
        """
        select a.id from ExamAttempt a
        where a.exam.studyClass is not null and a.status = 'IN_PROGRESS'
          and (a.deadlineAt <= :now or a.monitoringStatus = 'LOCKED')
        order by a.deadlineAt, a.id
        """
    )
    List<Long> findExpiredClassAttemptIds(@Param("now") java.time.Instant now, Pageable pageable);

    Optional<ExamAttempt> findByIdAndExamIdAndStudentId(Long id, Long examId, Long studentId);

    boolean existsByExamId(Long examId);

    @Query(
        """
        select count(a) > 0 from ExamAttempt a
        where a.student.id = :studentId and a.exam.id <> :examId
          and a.status = 'IN_PROGRESS' and a.exam.assessmentType not in ('PRACTICE', 'PARENT_PRACTICE')
          and (a.deadlineAt is null or a.deadlineAt > :now)
        """
    )
    boolean existsOtherActiveExamAttempt(
        @Param("studentId") Long studentId,
        @Param("examId") Long examId,
        @Param("now") java.time.Instant now
    );

    List<ExamAttempt> findByExamStudyClassIdAndStatus(Long classId, String status);

    List<ExamAttempt> findByExamStudyClassIdAndStatusIn(Long classId, Collection<String> statuses);

    @Query(
        """
        select a.id from ExamAttempt a
        where a.status = 'IN_PROGRESS' and a.deadlineAt <= :now and a.presentationSnapshot is not null
          and a.exam.course is not null and a.exam.studyClass is null and a.exam.classMaterial is null
          and a.exam.assessmentType in ('EXAM', 'LESSON_QUIZ', 'CHAPTER_QUIZ')
        order by a.deadlineAt asc, a.id asc
        """
    )
    List<Long> findExpiredCourseAttemptIds(@Param("now") java.time.Instant now, Pageable pageable);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from ExamAttempt a where a.id = :id")
    Optional<ExamAttempt> findByIdForUpdate(@Param("id") Long id);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from ExamAttempt a where a.id = :attemptId and a.exam.id = :examId and a.student.id = :studentId")
    Optional<ExamAttempt> findForAnswerUpdate(
        @Param("attemptId") Long attemptId,
        @Param("examId") Long examId,
        @Param("studentId") Long studentId
    );

    @Query("select examAttempt from ExamAttempt examAttempt where examAttempt.student.login = ?#{authentication.name}")
    List<ExamAttempt> findByStudentIsCurrentUser();

    default Optional<ExamAttempt> findOneWithEagerRelationships(Long id) {
        return this.findOneWithToOneRelationships(id);
    }

    default List<ExamAttempt> findAllWithEagerRelationships() {
        return this.findAllWithToOneRelationships();
    }

    default Page<ExamAttempt> findAllWithEagerRelationships(Pageable pageable) {
        return this.findAllWithToOneRelationships(pageable);
    }

    @Query(
        value = "select examAttempt from ExamAttempt examAttempt left join fetch examAttempt.student",
        countQuery = "select count(examAttempt) from ExamAttempt examAttempt"
    )
    Page<ExamAttempt> findAllWithToOneRelationships(Pageable pageable);

    @Query("select examAttempt from ExamAttempt examAttempt left join fetch examAttempt.student")
    List<ExamAttempt> findAllWithToOneRelationships();

    @Query("select examAttempt from ExamAttempt examAttempt left join fetch examAttempt.student where examAttempt.id =:id")
    Optional<ExamAttempt> findOneWithToOneRelationships(@Param("id") Long id);
}
