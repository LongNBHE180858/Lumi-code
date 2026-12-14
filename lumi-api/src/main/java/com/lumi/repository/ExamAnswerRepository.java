package com.lumi.repository;

import com.lumi.domain.ExamAnswer;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for the ExamAnswer entity.
 */
@SuppressWarnings("unused")
@Repository
public interface ExamAnswerRepository extends JpaRepository<ExamAnswer, Long>, JpaSpecificationExecutor<ExamAnswer> {
    List<ExamAnswer> findByAttemptId(Long attemptId);

    @Query("select answer from ExamAnswer answer join fetch answer.question where answer.attempt.id in :attemptIds")
    List<ExamAnswer> findWithQuestionByAttemptIds(@Param("attemptIds") Collection<Long> attemptIds);

    @Query(
        """
        select a from ExamAnswer a
        join fetch a.attempt att
        join fetch att.exam ex
        left join fetch ex.lesson les
        join fetch a.question q
        left join fetch q.previousQuestion pq
        where att.student.id = :studentId
          and a.isCorrect is not null
          and (ex.isDeleted is null or ex.isDeleted = false)
          and (ex.assessmentType is null or ex.assessmentType <> 'VIDEO_CHECKPOINT')
        order by a.updatedAt asc, a.id asc
        """
    )
    List<ExamAnswer> findGradedLearningAnswersByStudentId(@Param("studentId") Long studentId);

    @Query(
        """
        select a from ExamAnswer a
        join fetch a.attempt att
        join fetch a.question q
        left join fetch q.previousQuestion pq
        where att.exam.id = :examId
          and att.student.id = :studentId
          and a.isCorrect is not null
        order by a.updatedAt asc, a.id asc
        """
    )
    List<ExamAnswer> findGradedAnswersByExamIdAndStudentId(@Param("examId") Long examId, @Param("studentId") Long studentId);

    List<ExamAnswer> findByAttemptIdAndQuestionId(Long attemptId, Long questionId);

    List<ExamAnswer> findByAttemptIdIn(List<Long> attemptIds);
}
