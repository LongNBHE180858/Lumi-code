package com.lumi.repository;

import com.lumi.domain.Question;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for the Question entity.
 */
@Repository
public interface QuestionRepository extends JpaRepository<Question, Long>, JpaSpecificationExecutor<Question> {
    @Query("select question from Question question where question.createdBy.login = ?#{authentication.name}")
    List<Question> findByCreatedByIsCurrentUser();

    default Optional<Question> findOneWithEagerRelationships(Long id) {
        return this.findOneWithToOneRelationships(id);
    }

    default List<Question> findAllWithEagerRelationships() {
        return this.findAllWithToOneRelationships();
    }

    default Page<Question> findAllWithEagerRelationships(Pageable pageable) {
        return this.findAllWithToOneRelationships(pageable);
    }

    @Query(
        value = "select question from Question question left join fetch question.createdBy",
        countQuery = "select count(question) from Question question"
    )
    Page<Question> findAllWithToOneRelationships(Pageable pageable);

    @Query("select question from Question question left join fetch question.createdBy")
    List<Question> findAllWithToOneRelationships();

    @Query("select question from Question question left join fetch question.createdBy where question.id =:id")
    Optional<Question> findOneWithToOneRelationships(@Param("id") Long id);

    List<Question> findByBankIdAndIsDeletedFalseOrderByCreatedAtDesc(Long bankId);

    long countByBankIdAndIsDeletedFalse(Long bankId);

    boolean existsByBankIdAndContentIgnoreCaseAndIsDeletedFalse(Long bankId, String content);

    boolean existsByBankIdAndContentIgnoreCaseAndIsDeletedFalseAndIdNot(Long bankId, String content, Long id);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select question from Question question where question.id = :id")
    Optional<Question> findByIdForUpdate(@Param("id") Long id);

    // query ra câu hỏi tương tự
    List<Question> findByPreviousQuestionIdAndIsDeletedFalseOrderByCreatedAtAsc(Long parentQuestionId);

    List<Question> findByPreviousQuestionIdInAndIsDeletedFalseOrderByCreatedAtAsc(java.util.Collection<Long> parentQuestionIds);

    @Query(
        """
        select distinct q from Question q
        join QuestionKnowledgeLink l on l.question = q
        where l.knowledgeNode.id in :nodeIds
          and (q.isDeleted is null or q.isDeleted = false)
          and q.previousQuestion is null
          and (:lastId is null or q.id < :lastId)
          and (:difficultyTier is null
            or (:difficultyTier = 'EASY' and q.difficulty is not null and q.difficulty <= 2)
            or (:difficultyTier = 'HARD' and q.difficulty is not null and q.difficulty >= 4)
            or (:difficultyTier = 'MEDIUM' and (q.difficulty is null or (q.difficulty > 2 and q.difficulty < 4))))
          and (:keywordPattern is null or lower(q.content) like :keywordPattern)
          and exists (select 1 from QuestionOption o where o.question = q)
        order by q.id desc
        """
    )
    List<Question> findMcqQuestionsByKnowledgeNodeIds(
        @Param("nodeIds") java.util.Collection<Long> nodeIds,
        @Param("lastId") Long lastId,
        @Param("difficultyTier") String difficultyTier,
        @Param("keywordPattern") String keywordPattern,
        Pageable pageable
    );

    @Query(
        """
        select distinct q from Question q
        left join QuestionKnowledgeLink l on l.question = q
        where (q.subject.id = :subjectId or l.knowledgeNode.subject.id = :subjectId)
          and (q.isDeleted is null or q.isDeleted = false)
          and q.previousQuestion is null
          and (:lastId is null or q.id < :lastId)
          and (:difficultyTier is null
            or (:difficultyTier = 'EASY' and q.difficulty is not null and q.difficulty <= 2)
            or (:difficultyTier = 'HARD' and q.difficulty is not null and q.difficulty >= 4)
            or (:difficultyTier = 'MEDIUM' and (q.difficulty is null or (q.difficulty > 2 and q.difficulty < 4))))
          and (:keywordPattern is null or lower(q.content) like :keywordPattern)
          and exists (select 1 from QuestionOption o where o.question = q)
        order by q.id desc
        """
    )
    List<Question> findMcqQuestionsBySubjectId(
        @Param("subjectId") Long subjectId,
        @Param("lastId") Long lastId,
        @Param("difficultyTier") String difficultyTier,
        @Param("keywordPattern") String keywordPattern,
        Pageable pageable
    );
}
