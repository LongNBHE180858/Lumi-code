package com.lumi.service.mapper;

import com.lumi.domain.Chapter;
import com.lumi.domain.Course;
import com.lumi.service.dto.ChapterDTO;
import com.lumi.service.dto.CourseDTO;
import com.lumi.service.dto.KnowledgeLinkRef;
import java.util.List;
import org.hibernate.Hibernate;
import org.mapstruct.*;

/**
 * Mapper for the entity {@link Chapter} and its DTO {@link ChapterDTO}.
 */
@Mapper(componentModel = "spring")
public interface ChapterMapper extends EntityMapper<ChapterDTO, Chapter> {
    @Mapping(target = "course", source = "course", qualifiedByName = "courseId")
    @Mapping(target = "knowledgeNodeId", source = "knowledgeNode.id")
    @Mapping(target = "knowledgeNodeTitle", source = "knowledgeNode.title")
    @Mapping(target = "knowledgeNodes", ignore = true)
    ChapterDTO toDto(Chapter s);

    @Mapping(target = "knowledgeNode", ignore = true)
    @Mapping(target = "knowledgeNodes", ignore = true)
    Chapter toEntity(ChapterDTO dto);

    @Mapping(target = "knowledgeNode", ignore = true)
    @Mapping(target = "knowledgeNodes", ignore = true)
    void partialUpdate(@MappingTarget Chapter entity, ChapterDTO dto);

    @AfterMapping
    default void populateKnowledgeNodes(Chapter source, @MappingTarget ChapterDTO target) {
        if (
            source.getKnowledgeNodes() != null &&
            Hibernate.isInitialized(source.getKnowledgeNodes()) &&
            !source.getKnowledgeNodes().isEmpty()
        ) {
            List<KnowledgeLinkRef> refs = source
                .getKnowledgeNodes()
                .stream()
                .map(kn -> new KnowledgeLinkRef(kn.getId(), kn.getTitle()))
                .toList();
            target.setKnowledgeNodes(refs);
            if (target.getKnowledgeNodeId() == null) {
                target.setKnowledgeNodeId(refs.get(0).id());
                target.setKnowledgeNodeTitle(refs.get(0).title());
            }
        } else if (target.getKnowledgeNodeId() != null) {
            target.setKnowledgeNodes(List.of(new KnowledgeLinkRef(target.getKnowledgeNodeId(), target.getKnowledgeNodeTitle())));
        } else {
            target.setKnowledgeNodes(List.of());
        }
    }

    @Named("courseId")
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "id", source = "id")
    CourseDTO toDtoCourseId(Course course);
}
