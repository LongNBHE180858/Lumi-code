package com.lumi.service.mapper;

import com.lumi.domain.Chapter;
import com.lumi.domain.Lesson;
import com.lumi.service.dto.ChapterDTO;
import com.lumi.service.dto.KnowledgeLinkRef;
import com.lumi.service.dto.LessonDTO;
import java.util.List;
import org.hibernate.Hibernate;
import org.mapstruct.*;

/**
 * Mapper for the entity {@link Lesson} and its DTO {@link LessonDTO}.
 */
@Mapper(componentModel = "spring")
public interface LessonMapper extends EntityMapper<LessonDTO, Lesson> {
    @Mapping(target = "chapter", source = "chapter", qualifiedByName = "chapterId")
    @Mapping(target = "knowledgeNodeId", source = "knowledgeNode.id")
    @Mapping(target = "knowledgeNodeTitle", source = "knowledgeNode.title")
    @Mapping(target = "knowledgeNodes", ignore = true)
    LessonDTO toDto(Lesson s);

    @Mapping(target = "knowledgeNode", ignore = true)
    @Mapping(target = "knowledgeNodes", ignore = true)
    Lesson toEntity(LessonDTO dto);

    @Mapping(target = "knowledgeNode", ignore = true)
    @Mapping(target = "knowledgeNodes", ignore = true)
    void partialUpdate(@MappingTarget Lesson entity, LessonDTO dto);

    @AfterMapping
    default void populateKnowledgeNodes(Lesson source, @MappingTarget LessonDTO target) {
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

    @Named("chapterId")
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "id", source = "id")
    ChapterDTO toDtoChapterId(Chapter chapter);
}
