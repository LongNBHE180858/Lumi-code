package com.lumi.repository;

import com.lumi.domain.QuestionKnowledgeLink;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for the QuestionKnowledgeLink entity.
 */
@SuppressWarnings("unused")
@Repository
public interface QuestionKnowledgeLinkRepository
    extends JpaRepository<QuestionKnowledgeLink, Long>, JpaSpecificationExecutor<QuestionKnowledgeLink>
{
    @EntityGraph(attributePaths = { "knowledgeNode" })
    List<QuestionKnowledgeLink> findByQuestionId(Long questionId);

    @EntityGraph(attributePaths = { "knowledgeNode" })
    List<QuestionKnowledgeLink> findByQuestionIdOrderByIdAsc(Long questionId);

    @EntityGraph(attributePaths = { "knowledgeNode", "question" })
    List<QuestionKnowledgeLink> findByQuestionIdInOrderByIdAsc(Collection<Long> questionIds);

    Optional<QuestionKnowledgeLink> findFirstByQuestionId(Long questionId);

    @Modifying
    @Query("delete from QuestionKnowledgeLink link where link.question.id = :questionId")
    void deleteByQuestionId(@Param("questionId") Long questionId);

    @Query("select link from QuestionKnowledgeLink link where link.question.bank.id = :bankId")
    List<QuestionKnowledgeLink> findByBankId(@Param("bankId") Long bankId);

    boolean existsByKnowledgeNodeIdIn(Collection<Long> knowledgeNodeIds);

    @Query("select link from QuestionKnowledgeLink link left join fetch link.knowledgeNode where link.question.id in :questionIds")
    List<QuestionKnowledgeLink> findByQuestionIdInWithNode(@Param("questionIds") java.util.Collection<Long> questionIds);

    List<QuestionKnowledgeLink> findByKnowledgeNodeId(Long knowledgeNodeId);
}
