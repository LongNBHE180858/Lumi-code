package com.lumi.repository;

import com.lumi.domain.KnowledgeNode;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for the KnowledgeNode entity.
 */
@SuppressWarnings("unused")
@Repository
public interface KnowledgeNodeRepository extends JpaRepository<KnowledgeNode, Long>, JpaSpecificationExecutor<KnowledgeNode> {
    default Optional<KnowledgeNode> findOneWithEagerRelationships(Long id) {
        return this.findOneWithToOneRelationships(id);
    }

    default List<KnowledgeNode> findAllWithEagerRelationships() {
        return this.findAllWithToOneRelationships();
    }

    default Page<KnowledgeNode> findAllWithEagerRelationships(Pageable pageable) {
        return this.findAllWithToOneRelationships(pageable);
    }

    @Query(
        value = "select knowledgeNode from KnowledgeNode knowledgeNode left join fetch knowledgeNode.subject",
        countQuery = "select count(knowledgeNode) from KnowledgeNode knowledgeNode"
    )
    Page<KnowledgeNode> findAllWithToOneRelationships(Pageable pageable);

    @Query("select knowledgeNode from KnowledgeNode knowledgeNode left join fetch knowledgeNode.subject")
    List<KnowledgeNode> findAllWithToOneRelationships();

    @Query("select knowledgeNode from KnowledgeNode knowledgeNode left join fetch knowledgeNode.subject where knowledgeNode.id =:id")
    Optional<KnowledgeNode> findOneWithToOneRelationships(@Param("id") Long id);

    List<KnowledgeNode> findAllBySubjectId(Long subjectId);

    @Query(
        "select knowledgeNode from KnowledgeNode knowledgeNode left join fetch knowledgeNode.subject left join fetch knowledgeNode.grade where knowledgeNode.subject.id = :subjectId order by knowledgeNode.orderIndex asc nulls last, knowledgeNode.id asc"
    )
    List<KnowledgeNode> findAllWithSubjectBySubjectId(@Param("subjectId") Long subjectId);

    @Query(
        "select knowledgeNode from KnowledgeNode knowledgeNode left join fetch knowledgeNode.subject left join fetch knowledgeNode.grade where knowledgeNode.subject.id = :subjectId and knowledgeNode.grade.id = :gradeId order by knowledgeNode.orderIndex asc nulls last, knowledgeNode.id asc"
    )
    List<KnowledgeNode> findAllWithSubjectAndGradeBySubjectIdAndGradeId(@Param("subjectId") Long subjectId, @Param("gradeId") Long gradeId);

    @Query(
        "select knowledgeNode from KnowledgeNode knowledgeNode left join fetch knowledgeNode.subject left join fetch knowledgeNode.grade where knowledgeNode.subject.id = :subjectId and (knowledgeNode.grade is null or knowledgeNode.grade.id = :gradeId) order by knowledgeNode.orderIndex asc nulls last, knowledgeNode.id asc"
    )
    List<KnowledgeNode> findAllForCourseContext(@Param("subjectId") Long subjectId, @Param("gradeId") Long gradeId);

    Optional<KnowledgeNode> findFirstByTitleIgnoreCase(String title);

    @Query("select n from KnowledgeNode n where n.studyClass.id = :classId and lower(trim(n.title)) = lower(trim(:title))")
    Optional<KnowledgeNode> findByClassIdAndNormalizedTitle(@Param("classId") Long classId, @Param("title") String title);

    @Query("select n from KnowledgeNode n where n.studyClass.id = :classId order by lower(n.title) asc")
    List<KnowledgeNode> findAllByStudyClassIdOrderByTitle(@Param("classId") Long classId);

    @Query("select n from KnowledgeNode n where n.studyClass is null and lower(trim(n.title)) = lower(trim(:title))")
    Optional<KnowledgeNode> findGlobalByNormalizedTitle(@Param("title") String title);

    Optional<KnowledgeNode> findFirstByCode(String code);

    Optional<KnowledgeNode> findFirstBySubjectIdAndGradeIdAndTitleIgnoreCase(Long subjectId, Long gradeId, String title);

    Optional<KnowledgeNode> findFirstBySubjectIdAndGradeIsNullAndTitleIgnoreCase(Long subjectId, String title);
}
