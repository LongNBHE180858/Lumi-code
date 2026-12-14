package com.lumi.service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A DTO representing a node in the Knowledge Graph for a Subject (optionally scoped by Grade and Semester).
 */
public class KnowledgeGraphNodeDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;

    @NotBlank
    @Size(max = 255)
    private String title;

    @Size(max = 50)
    private String type;

    private Long subjectId;

    private Long gradeId;

    private String gradeName;

    private Integer gradeLevel;

    private Integer semester;

    @Size(max = 100)
    private String code;

    private String description;

    private Integer orderIndex;

    private List<Long> parentNodeIds = new ArrayList<>();

    public KnowledgeGraphNodeDTO() {}

    public KnowledgeGraphNodeDTO(Long id, String title, String type, Long subjectId) {
        this.id = id;
        this.title = title;
        this.type = type;
        this.subjectId = subjectId;
    }

    public KnowledgeGraphNodeDTO(
        Long id,
        String title,
        String type,
        Long subjectId,
        Long gradeId,
        String gradeName,
        Integer gradeLevel,
        Integer semester,
        String code,
        String description,
        Integer orderIndex
    ) {
        this.id = id;
        this.title = title;
        this.type = type;
        this.subjectId = subjectId;
        this.gradeId = gradeId;
        this.gradeName = gradeName;
        this.gradeLevel = gradeLevel;
        this.semester = semester;
        this.code = code;
        this.description = description;
        this.orderIndex = orderIndex;
    }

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

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public Long getSubjectId() {
        return subjectId;
    }

    public void setSubjectId(Long subjectId) {
        this.subjectId = subjectId;
    }

    public Long getGradeId() {
        return gradeId;
    }

    public void setGradeId(Long gradeId) {
        this.gradeId = gradeId;
    }

    public String getGradeName() {
        return gradeName;
    }

    public void setGradeName(String gradeName) {
        this.gradeName = gradeName;
    }

    public Integer getGradeLevel() {
        return gradeLevel;
    }

    public void setGradeLevel(Integer gradeLevel) {
        this.gradeLevel = gradeLevel;
    }

    public Integer getSemester() {
        return semester;
    }

    public void setSemester(Integer semester) {
        this.semester = semester;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Integer getOrderIndex() {
        return orderIndex;
    }

    public void setOrderIndex(Integer orderIndex) {
        this.orderIndex = orderIndex;
    }

    public List<Long> getParentNodeIds() {
        return parentNodeIds;
    }

    public void setParentNodeIds(List<Long> parentNodeIds) {
        this.parentNodeIds = parentNodeIds != null ? parentNodeIds : new ArrayList<>();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        KnowledgeGraphNodeDTO that = (KnowledgeGraphNodeDTO) o;
        return Objects.equals(id, that.id) && Objects.equals(title, that.title);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, title);
    }

    @Override
    public String toString() {
        return (
            "KnowledgeGraphNodeDTO{" +
            "id=" +
            id +
            ", title='" +
            title +
            '\'' +
            ", type='" +
            type +
            '\'' +
            ", subjectId=" +
            subjectId +
            ", gradeId=" +
            gradeId +
            ", semester=" +
            semester +
            '}'
        );
    }
}
