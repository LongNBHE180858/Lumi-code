package com.lumi.repository;

import com.lumi.domain.Lesson;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for the Lesson entity.
 */
@Repository
public interface LessonRepository extends JpaRepository<Lesson, Long>, JpaSpecificationExecutor<Lesson> {
    @Query(
        """
        select l from Lesson l join fetch l.chapter ch join fetch ch.course c
        left join fetch c.subject left join fetch c.grade
        where l.id = :id and l.status = com.lumi.domain.enumeration.RecordStatus.ACTIVE
        and c.status = com.lumi.domain.enumeration.RecordStatus.ACTIVE and (c.isDeleted is null or c.isDeleted = false)
        and exists (select e.id from CourseEnrollment e where e.course = c and e.student.login = :login
            and e.status = 'ACTIVE' and (e.expiresAt is null or e.expiresAt > CURRENT_TIMESTAMP))
        """
    )
    Optional<Lesson> findAccessibleForAi(@Param("id") Long id, @Param("login") String login);

    @EntityGraph(attributePaths = { "knowledgeNode", "knowledgeNodes" })
    List<Lesson> findByChapterCourseIdOrderByOrderIndexAscIdAsc(Long courseId);

    @EntityGraph(attributePaths = { "knowledgeNode", "knowledgeNodes" })
    List<Lesson> findByChapterIdOrderByOrderIndexAscIdAsc(Long chapterId);

    @Query(
        """
        select l from Lesson l
        join fetch l.chapter ch
        where ch.course.id = :courseId
          and l.status = com.lumi.domain.enumeration.RecordStatus.ACTIVE
        order by ch.orderIndex asc, ch.id asc, l.orderIndex asc, l.id asc
        """
    )
    List<Lesson> findActiveLessonsByCourseId(@Param("courseId") Long courseId);

    default Optional<Lesson> findOneWithEagerRelationships(Long id) {
        return this.findOneWithToOneRelationships(id);
    }

    default List<Lesson> findAllWithEagerRelationships() {
        return this.findAllWithToOneRelationships();
    }

    default Page<Lesson> findAllWithEagerRelationships(Pageable pageable) {
        return this.findAllWithToOneRelationships(pageable);
    }

    @Query(
        value = "select lesson from Lesson lesson left join fetch lesson.chapter",
        countQuery = "select count(lesson) from Lesson lesson"
    )
    Page<Lesson> findAllWithToOneRelationships(Pageable pageable);

    @Query("select lesson from Lesson lesson left join fetch lesson.chapter")
    List<Lesson> findAllWithToOneRelationships();

    @Query("select lesson from Lesson lesson left join fetch lesson.chapter where lesson.id =:id")
    Optional<Lesson> findOneWithToOneRelationships(@Param("id") Long id);

    @Query(
        "select lesson from Lesson lesson join lesson.chapter chapter where chapter.course.id = :courseId and (lesson.status is null or lesson.status = 'ACTIVE') order by chapter.orderIndex asc, lesson.orderIndex asc"
    )
    List<Lesson> findByChapterCourseId(@Param("courseId") Long courseId);

    @Query(
        """
        select
            l.chapter.course.id as courseId,
            count(l.id) as lessonCount
        from Lesson l
        where l.chapter.course.id in :courseIds
          and l.status = com.lumi.domain.enumeration.RecordStatus.ACTIVE
        group by l.chapter.course.id
        """
    )
    List<CourseLessonCount> countActiveLessonsByCourseIds(@Param("courseIds") List<Long> courseIds);

    interface CourseLessonCount {
        Long getCourseId();
        Long getLessonCount();
    }

    boolean existsByKnowledgeNodeIdIn(java.util.Collection<Long> knowledgeNodeIds);

    @Query("select (count(l) > 0) from Lesson l left join l.knowledgeNodes kn where l.knowledgeNode.id in :ids or kn.id in :ids")
    boolean existsAnyLinkByKnowledgeNodeIdIn(@Param("ids") java.util.Collection<Long> knowledgeNodeIds);

    @Query(
        """
        select distinct l from Lesson l
        join fetch l.chapter ch
        join fetch ch.course c
        left join l.knowledgeNodes kn
        where (l.knowledgeNode.id in :nodeIds or kn.id in :nodeIds)
          and l.status = com.lumi.domain.enumeration.RecordStatus.ACTIVE
          and c.status = com.lumi.domain.enumeration.RecordStatus.ACTIVE
          and (c.isDeleted is null or c.isDeleted = false)
        order by c.isSystemCourse desc nulls last, c.id asc, ch.orderIndex asc, l.orderIndex asc
        """
    )
    List<Lesson> findActivePublishedLessonsByKnowledgeNodeIds(@Param("nodeIds") java.util.Collection<Long> nodeIds);

    @Query(
        """
        select distinct l from Lesson l
        join fetch l.chapter ch
        join fetch ch.course c
        left join fetch c.grade g
        where c.subject.id = :subjectId
          and g.level in :gradeLevels
          and l.status = com.lumi.domain.enumeration.RecordStatus.ACTIVE
          and c.status = com.lumi.domain.enumeration.RecordStatus.ACTIVE
          and (c.isDeleted is null or c.isDeleted = false)
        order by c.isSystemCourse desc nulls last, c.id asc, ch.orderIndex asc, l.orderIndex asc
        """
    )
    List<Lesson> findActivePublishedLessonsBySubjectAndGrades(
        @Param("subjectId") Long subjectId,
        @Param("gradeLevels") java.util.Collection<Integer> gradeLevels
    );
}
