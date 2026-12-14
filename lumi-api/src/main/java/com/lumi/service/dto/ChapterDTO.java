package com.lumi.service.dto;

import jakarta.validation.constraints.*;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A DTO for the {@link com.lumi.domain.Chapter} entity.
 */
@SuppressWarnings("common-java:DuplicatedBlocks")
public class ChapterDTO implements Serializable {

    private Long id;

    @NotNull
    @Size(max = 255)
    private String title;

    @NotNull
    @Min(value = 0)
    private Integer orderIndex;

    @NotNull
    private CourseDTO course;

    private Long knowledgeNodeId;

    private String knowledgeNodeTitle;

    private List<KnowledgeLinkRef> knowledgeNodes = new ArrayList<>();

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public Integer getOrderIndex() {
        return orderIndex;
    }

    public void setOrderIndex(Integer orderIndex) {
        this.orderIndex = orderIndex;
    }

    public CourseDTO getCourse() {
        return course;
    }

    public void setCourse(CourseDTO course) {
        this.course = course;
    }

    public Long getKnowledgeNodeId() {
        return knowledgeNodeId;
    }

    public void setKnowledgeNodeId(Long knowledgeNodeId) {
        this.knowledgeNodeId = knowledgeNodeId;
    }

    public String getKnowledgeNodeTitle() {
        return knowledgeNodeTitle;
    }

    public void setKnowledgeNodeTitle(String knowledgeNodeTitle) {
        this.knowledgeNodeTitle = knowledgeNodeTitle;
    }

    public List<KnowledgeLinkRef> getKnowledgeNodes() {
        return knowledgeNodes;
    }

    public void setKnowledgeNodes(List<KnowledgeLinkRef> knowledgeNodes) {
        this.knowledgeNodes = knowledgeNodes != null ? knowledgeNodes : new ArrayList<>();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ChapterDTO)) {
            return false;
        }

        ChapterDTO chapterDTO = (ChapterDTO) o;
        if (this.id == null) {
            return false;
        }
        return Objects.equals(this.id, chapterDTO.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(this.id);
    }

    // prettier-ignore
    @Override
    public String toString() {
        return "ChapterDTO{" +
            "id=" + getId() +
            ", title='" + getTitle() + "'" +
            ", orderIndex=" + getOrderIndex() +
            ", course=" + getCourse() +
            "}";
    }
}
