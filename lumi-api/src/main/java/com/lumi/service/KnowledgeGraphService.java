package com.lumi.service;

import com.lumi.service.dto.GradeDTO;
import com.lumi.service.dto.KnowledgeGraphDTO;
import com.lumi.service.dto.SubjectDTO;
import java.util.List;

/**
 * Service Interface for managing the Knowledge Graph of a Subject.
 */
public interface KnowledgeGraphService {
    /**
     * Get list of subjects for Knowledge Graph management.
     *
     * @return list of SubjectDTOs.
     */
    List<SubjectDTO> getAvailableSubjects();

    /**
     * Get list of grades ordered by level ascending.
     *
     * @return list of GradeDTOs.
     */
    List<GradeDTO> getAvailableGrades();

    /**
     * Load the knowledge graph for a subject (all grades).
     *
     * @param subjectId the identifier of the subject.
     * @return the complete KnowledgeGraphDTO.
     */
    KnowledgeGraphDTO loadGraph(Long subjectId);

    /**
     * Load the knowledge graph for a subject, optionally filtered by grade.
     *
     * @param subjectId the identifier of the subject.
     * @param gradeId optional grade filter.
     * @return the KnowledgeGraphDTO.
     */
    KnowledgeGraphDTO loadGraph(Long subjectId, Long gradeId);

    /**
     * Validate a candidate knowledge graph without persisting.
     *
     * @param subjectId the subject identifier.
     * @param candidateGraph the complete candidate graph.
     */
    void validateGraph(Long subjectId, KnowledgeGraphDTO candidateGraph);

    /**
     * Atomically validate and persist the knowledge graph for a subject (and optional grade scope).
     *
     * @param subjectId the subject identifier.
     * @param candidateGraph the candidate graph to persist.
     * @return the saved KnowledgeGraphDTO with stable persistent IDs.
     */
    KnowledgeGraphDTO saveGraph(Long subjectId, KnowledgeGraphDTO candidateGraph);

    /**
     * Sync standard SGK chapters & lessons into the Knowledge Graph for a subject and optional grade.
     *
     * @param subjectId the subject identifier.
     * @param gradeId optional grade identifier (if null, syncs all available grades).
     * @return the resulting KnowledgeGraphDTO.
     */
    KnowledgeGraphDTO syncSgkToGraph(Long subjectId, Long gradeId);
}
