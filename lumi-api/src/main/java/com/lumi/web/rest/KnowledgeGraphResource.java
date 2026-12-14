package com.lumi.web.rest;

import com.lumi.security.AuthoritiesConstants;
import com.lumi.service.KnowledgeGraphService;
import com.lumi.service.dto.GradeDTO;
import com.lumi.service.dto.KnowledgeGraphDTO;
import com.lumi.service.dto.SubjectDTO;
import jakarta.validation.Valid;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * REST controller for managing Knowledge Graphs.
 * Restricted to administrators only.
 */
@RestController
@RequestMapping("/api/admin/knowledge-graph")
@PreAuthorize("hasAuthority('" + AuthoritiesConstants.ADMIN + "')")
public class KnowledgeGraphResource {

    private static final Logger LOG = LoggerFactory.getLogger(KnowledgeGraphResource.class);

    private final KnowledgeGraphService knowledgeGraphService;

    public KnowledgeGraphResource(KnowledgeGraphService knowledgeGraphService) {
        this.knowledgeGraphService = knowledgeGraphService;
    }

    /**
     * {@code GET /api/admin/knowledge-graph/subjects} : Get list of subjects for Knowledge Graph.
     */
    @GetMapping("/subjects")
    public ResponseEntity<List<SubjectDTO>> getAvailableSubjects() {
        LOG.debug("REST request to get available Knowledge Graph subjects");
        List<SubjectDTO> subjects = knowledgeGraphService.getAvailableSubjects();
        return ResponseEntity.ok(subjects);
    }

    /**
     * {@code GET /api/admin/knowledge-graph/grades} : Get list of grades for Knowledge Graph filtering.
     */
    @GetMapping("/grades")
    public ResponseEntity<List<GradeDTO>> getAvailableGrades() {
        LOG.debug("REST request to get available Knowledge Graph grades");
        return ResponseEntity.ok(knowledgeGraphService.getAvailableGrades());
    }

    /**
     * {@code GET /api/admin/knowledge-graph/:subjectId} : Get knowledge graph for a subject (optionally filtered by gradeId).
     */
    @GetMapping("/{subjectId}")
    public ResponseEntity<KnowledgeGraphDTO> getKnowledgeGraph(
        @PathVariable("subjectId") Long subjectId,
        @RequestParam(name = "gradeId", required = false) Long gradeId
    ) {
        LOG.debug("REST request to get Knowledge Graph for subject: {}, grade: {}", subjectId, gradeId);
        KnowledgeGraphDTO graphDTO = knowledgeGraphService.loadGraph(subjectId, gradeId);
        return ResponseEntity.ok(graphDTO);
    }

    /**
     * {@code PUT /api/admin/knowledge-graph/:subjectId} : Validate and save knowledge graph for a subject.
     */
    @PutMapping("/{subjectId}")
    public ResponseEntity<KnowledgeGraphDTO> saveKnowledgeGraph(
        @PathVariable("subjectId") Long subjectId,
        @Valid @RequestBody KnowledgeGraphDTO candidateGraph
    ) {
        LOG.debug("REST request to save Knowledge Graph for subject: {}", subjectId);
        KnowledgeGraphDTO saved = knowledgeGraphService.saveGraph(subjectId, candidateGraph);
        return ResponseEntity.ok(saved);
    }

    /**
     * {@code POST /api/admin/knowledge-graph/:subjectId/sync-sgk} : Sync standard SGK chapters & lessons into Knowledge Graph.
     */
    @PostMapping("/{subjectId}/sync-sgk")
    public ResponseEntity<KnowledgeGraphDTO> syncSgkToGraph(
        @PathVariable("subjectId") Long subjectId,
        @RequestParam(name = "gradeId", required = false) Long gradeId
    ) {
        LOG.debug("REST request to sync SGK into Knowledge Graph for subject: {}, grade: {}", subjectId, gradeId);
        return ResponseEntity.ok(knowledgeGraphService.syncSgkToGraph(subjectId, gradeId));
    }
}
