package com.lumi.service.impl;

import com.lumi.domain.Course;
import com.lumi.domain.Grade;
import com.lumi.domain.KnowledgeEdge;
import com.lumi.domain.KnowledgeNode;
import com.lumi.domain.Subject;
import com.lumi.repository.ChapterRepository;
import com.lumi.repository.GradeRepository;
import com.lumi.repository.KnowledgeEdgeRepository;
import com.lumi.repository.KnowledgeNodeRepository;
import com.lumi.repository.LessonRepository;
import com.lumi.repository.QuestionKnowledgeLinkRepository;
import com.lumi.repository.StudentKnowledgeProgressRepository;
import com.lumi.repository.SubjectRepository;
import com.lumi.service.KnowledgeGraphService;
import com.lumi.service.SgkCurriculumCatalog;
import com.lumi.service.dto.GradeDTO;
import com.lumi.service.dto.KnowledgeGraphDTO;
import com.lumi.service.dto.KnowledgeGraphEdgeDTO;
import com.lumi.service.dto.KnowledgeGraphNodeDTO;
import com.lumi.service.dto.SubjectDTO;
import com.lumi.service.mapper.GradeMapper;
import com.lumi.service.mapper.SubjectMapper;
import com.lumi.web.rest.errors.BadRequestAlertException;
import com.lumi.web.rest.errors.GraphCycleException;
import java.util.*;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service Implementation for managing Knowledge Graphs across Subjects and Grades,
 * supporting both hierarchical (CONTAINS) and dependency (PREREQUISITE) relationships.
 */
@Service
@Transactional
public class KnowledgeGraphServiceImpl implements KnowledgeGraphService {

    private static final Logger LOG = LoggerFactory.getLogger(KnowledgeGraphServiceImpl.class);
    private static final String ENTITY_NAME = "knowledgeGraph";

    private final SubjectRepository subjectRepository;
    private final KnowledgeNodeRepository knowledgeNodeRepository;
    private final KnowledgeEdgeRepository knowledgeEdgeRepository;
    private final SubjectMapper subjectMapper;

    @Autowired(required = false)
    private GradeRepository gradeRepository;

    @Autowired(required = false)
    private GradeMapper gradeMapper;

    @Autowired(required = false)
    private SgkCurriculumCatalog sgkCurriculumCatalog;

    @Autowired(required = false)
    private QuestionKnowledgeLinkRepository questionKnowledgeLinkRepository;

    @Autowired(required = false)
    private StudentKnowledgeProgressRepository studentKnowledgeProgressRepository;

    @Autowired(required = false)
    private ChapterRepository chapterRepository;

    @Autowired(required = false)
    private LessonRepository lessonRepository;

    public KnowledgeGraphServiceImpl(
        SubjectRepository subjectRepository,
        KnowledgeNodeRepository knowledgeNodeRepository,
        KnowledgeEdgeRepository knowledgeEdgeRepository,
        SubjectMapper subjectMapper
    ) {
        this.subjectRepository = subjectRepository;
        this.knowledgeNodeRepository = knowledgeNodeRepository;
        this.knowledgeEdgeRepository = knowledgeEdgeRepository;
        this.subjectMapper = subjectMapper;
    }

    @Override
    @Transactional(readOnly = true)
    public List<SubjectDTO> getAvailableSubjects() {
        LOG.debug("Fetching available subjects for Knowledge Graph");
        List<Subject> allSubjects = subjectRepository.findAll();
        List<Subject> sorted = allSubjects
            .stream()
            .filter(s -> s.getName() != null && !s.getName().isBlank())
            .sorted(Comparator.comparing(Subject::getId))
            .collect(Collectors.toList());
        return subjectMapper.toDto(sorted);
    }

    @Override
    @Transactional(readOnly = true)
    public List<GradeDTO> getAvailableGrades() {
        if (gradeRepository == null || gradeMapper == null) return List.of();
        return gradeMapper.toDto(gradeRepository.findAllByOrderByLevelAsc());
    }

    @Override
    @Transactional(readOnly = true)
    public KnowledgeGraphDTO loadGraph(Long subjectId) {
        return loadGraph(subjectId, null);
    }

    @Override
    @Transactional(readOnly = true)
    public KnowledgeGraphDTO loadGraph(Long subjectId, Long gradeId) {
        LOG.debug("Loading knowledge graph for subjectId: {}, gradeId: {}", subjectId, gradeId);
        if (subjectId == null) {
            throw new BadRequestAlertException("Subject ID cannot be null", ENTITY_NAME, "subjectIdRequired");
        }

        Subject subject = subjectRepository
            .findById(subjectId)
            .orElseThrow(() -> new BadRequestAlertException("Subject not found with ID: " + subjectId, ENTITY_NAME, "subjectNotFound"));

        List<KnowledgeNode> nodes =
            gradeId != null
                ? knowledgeNodeRepository.findAllWithSubjectAndGradeBySubjectIdAndGradeId(subjectId, gradeId)
                : knowledgeNodeRepository.findAllWithSubjectBySubjectId(subjectId);

        Set<Long> loadedNodeIds = nodes.stream().map(KnowledgeNode::getId).collect(Collectors.toSet());
        List<KnowledgeEdge> allSubjectEdges = knowledgeEdgeRepository.findAllBySubjectId(subjectId);

        // Build parent lookup from CONTAINS edges
        Map<Long, List<Long>> parentIdsByChild = new HashMap<>();
        List<KnowledgeGraphEdgeDTO> edgeDTOs = new ArrayList<>();
        for (KnowledgeEdge e : allSubjectEdges) {
            if (e.getFromNode() == null || e.getToNode() == null) continue;
            Long fromId = e.getFromNode().getId();
            Long toId = e.getToNode().getId();
            if (!loadedNodeIds.contains(fromId) || !loadedNodeIds.contains(toId)) continue;

            String rawRel = e.getRelationType();
            if (
                rawRel != null &&
                !rawRel.isBlank() &&
                !rawRel.equalsIgnoreCase(KnowledgeGraphEdgeDTO.RELATION_TYPE_PREREQUISITE) &&
                !rawRel.equalsIgnoreCase(KnowledgeGraphEdgeDTO.RELATION_TYPE_CONTAINS)
            ) {
                continue;
            }
            String rel = normalizeRelationType(rawRel);
            if (KnowledgeGraphEdgeDTO.RELATION_TYPE_CONTAINS.equals(rel)) {
                parentIdsByChild.computeIfAbsent(toId, k -> new ArrayList<>()).add(fromId);
            }
            edgeDTOs.add(new KnowledgeGraphEdgeDTO(e.getId(), fromId, toId, rel));
        }

        KnowledgeGraphDTO graphDTO = new KnowledgeGraphDTO(subject.getId(), subject.getName(), subject.getDescription());
        graphDTO.setGradeId(gradeId);

        List<KnowledgeGraphNodeDTO> nodeDTOs = nodes
            .stream()
            .map(n -> {
                KnowledgeGraphNodeDTO dto = toNodeDto(n, subjectId);
                dto.setParentNodeIds(parentIdsByChild.getOrDefault(n.getId(), List.of()));
                return dto;
            })
            .collect(Collectors.toList());

        graphDTO.setNodes(nodeDTOs);
        graphDTO.setEdges(edgeDTOs);
        return graphDTO;
    }

    @Override
    @Transactional(readOnly = true)
    public void validateGraph(Long subjectId, KnowledgeGraphDTO candidateGraph) {
        LOG.debug("Validating candidate graph for subjectId: {}", subjectId);
        if (subjectId == null) {
            throw new BadRequestAlertException("Subject ID cannot be null", ENTITY_NAME, "subjectIdRequired");
        }
        if (candidateGraph == null) {
            throw new BadRequestAlertException("Candidate graph cannot be null", ENTITY_NAME, "graphRequired");
        }
        if (candidateGraph.getSubjectId() != null && !subjectId.equals(candidateGraph.getSubjectId())) {
            throw new BadRequestAlertException("Subject ID in payload does not match URL path", ENTITY_NAME, "subjectIdMismatch");
        }

        subjectRepository
            .findById(subjectId)
            .orElseThrow(() -> new BadRequestAlertException("Subject not found with ID: " + subjectId, ENTITY_NAME, "subjectNotFound"));

        List<KnowledgeGraphNodeDTO> nodes = candidateGraph.getNodes() != null ? candidateGraph.getNodes() : Collections.emptyList();
        List<KnowledgeGraphEdgeDTO> edges = candidateGraph.getEdges() != null ? candidateGraph.getEdges() : Collections.emptyList();

        // 1. Check duplicate node IDs in request
        Set<Long> seenNodeIds = new HashSet<>();
        for (KnowledgeGraphNodeDTO node : nodes) {
            if (node.getId() != null) {
                if (!seenNodeIds.add(node.getId())) {
                    throw new BadRequestAlertException("Duplicate node ID in request: " + node.getId(), ENTITY_NAME, "duplicateNodeId");
                }
            }
        }

        // 2. Validate node fields
        for (KnowledgeGraphNodeDTO node : nodes) {
            if (node.getTitle() == null || node.getTitle().trim().isEmpty()) {
                throw new BadRequestAlertException("Node title cannot be blank", ENTITY_NAME, "nodeTitleRequired");
            }
            if (node.getTitle().length() > 255) {
                throw new BadRequestAlertException("Node title cannot exceed 255 characters", ENTITY_NAME, "nodeTitleTooLong");
            }
            if (node.getType() != null && node.getType().length() > 50) {
                throw new BadRequestAlertException("Node type cannot exceed 50 characters", ENTITY_NAME, "nodeTypeTooLong");
            }
        }

        // 3. Validate edges and endpoints
        Map<Long, KnowledgeGraphNodeDTO> nodeMap = nodes
            .stream()
            .filter(n -> n.getId() != null)
            .collect(Collectors.toMap(KnowledgeGraphNodeDTO::getId, n -> n, (a, b) -> a));

        Set<Long> seenEdgeIds = new HashSet<>();
        Set<String> seenEdges = new HashSet<>();
        List<KnowledgeGraphEdgeDTO> prerequisiteEdges = new ArrayList<>();
        List<KnowledgeGraphEdgeDTO> containsEdges = new ArrayList<>();

        for (KnowledgeGraphEdgeDTO edge : edges) {
            if (edge.getId() != null && edge.getId() > 0) {
                if (!seenEdgeIds.add(edge.getId())) {
                    throw new BadRequestAlertException("Duplicate edge ID in request: " + edge.getId(), ENTITY_NAME, "duplicateEdgeId");
                }
            }
            if (edge.getFromNodeId() == null || edge.getToNodeId() == null) {
                throw new BadRequestAlertException(
                    "Edge endpoints (fromNodeId and toNodeId) cannot be null",
                    ENTITY_NAME,
                    "edgeEndpointsNull"
                );
            }

            if (!nodeMap.containsKey(edge.getFromNodeId())) {
                throw new BadRequestAlertException(
                    "Edge references unknown fromNode ID: " + edge.getFromNodeId(),
                    ENTITY_NAME,
                    "unknownNodeEndpoint"
                );
            }

            if (!nodeMap.containsKey(edge.getToNodeId())) {
                throw new BadRequestAlertException(
                    "Edge references unknown toNode ID: " + edge.getToNodeId(),
                    ENTITY_NAME,
                    "unknownNodeEndpoint"
                );
            }

            // Self-referencing check
            if (edge.getFromNodeId().equals(edge.getToNodeId())) {
                throw new BadRequestAlertException(
                    "Self-referencing prerequisite edge detected on node: " + edge.getFromNodeId(),
                    ENTITY_NAME,
                    "selfReferencingEdge"
                );
            }

            String rawRel = edge.getRelationType();
            String normalizedRel;
            if (rawRel == null || rawRel.trim().isEmpty() || rawRel.equalsIgnoreCase(KnowledgeGraphEdgeDTO.RELATION_TYPE_PREREQUISITE)) {
                normalizedRel = KnowledgeGraphEdgeDTO.RELATION_TYPE_PREREQUISITE;
            } else if (rawRel.equalsIgnoreCase(KnowledgeGraphEdgeDTO.RELATION_TYPE_CONTAINS)) {
                normalizedRel = KnowledgeGraphEdgeDTO.RELATION_TYPE_CONTAINS;
            } else {
                throw new BadRequestAlertException(
                    "Unsupported relationship type: " + rawRel + ". Allowed types: PREREQUISITE, CONTAINS.",
                    ENTITY_NAME,
                    "unsupportedRelationType"
                );
            }

            String edgeKey = edge.getFromNodeId() + "->" + edge.getToNodeId() + ":" + normalizedRel;
            if (!seenEdges.add(edgeKey)) {
                throw new BadRequestAlertException(
                    "Duplicate " +
                        normalizedRel.toLowerCase() +
                        " relationship between node " +
                        edge.getFromNodeId() +
                        " and " +
                        edge.getToNodeId(),
                    ENTITY_NAME,
                    "duplicateEdge"
                );
            }

            if (KnowledgeGraphEdgeDTO.RELATION_TYPE_CONTAINS.equals(normalizedRel)) {
                containsEdges.add(edge);
            } else {
                prerequisiteEdges.add(edge);
            }
        }

        // 4. Cycle Detection on both CONTAINS hierarchy and PREREQUISITE DAG
        detectCycles(nodes, prerequisiteEdges, "Circular prerequisite dependency detected: ");
        detectCycles(nodes, containsEdges, "Circular hierarchy dependency detected: ");
    }

    @Override
    @Transactional
    public KnowledgeGraphDTO saveGraph(Long subjectId, KnowledgeGraphDTO candidateGraph) {
        LOG.debug(
            "Saving knowledge graph for subjectId: {}, gradeScope: {}",
            subjectId,
            candidateGraph != null ? candidateGraph.getGradeId() : null
        );

        Subject subject = subjectRepository
            .findByIdForUpdate(subjectId)
            .orElseThrow(() -> new BadRequestAlertException("Subject not found with ID: " + subjectId, ENTITY_NAME, "subjectNotFound"));

        validateGraph(subjectId, candidateGraph);

        Long gradeScopeId = candidateGraph.getGradeId();
        List<KnowledgeNode> allSubjectNodes = knowledgeNodeRepository.findAllWithSubjectBySubjectId(subjectId);
        List<KnowledgeNode> existingNodesInScope =
            gradeScopeId != null
                ? allSubjectNodes
                      .stream()
                      .filter(n -> n.getGrade() != null && gradeScopeId.equals(n.getGrade().getId()))
                      .toList()
                : allSubjectNodes;
        Set<Long> allSubjectNodeIds = allSubjectNodes.stream().map(KnowledgeNode::getId).collect(Collectors.toSet());
        Set<Long> scopeNodeIds = existingNodesInScope.stream().map(KnowledgeNode::getId).collect(Collectors.toSet());

        List<KnowledgeEdge> allSubjectEdges = knowledgeEdgeRepository.findAllReferencingSubjectId(subjectId);
        Set<Long> allSubjectEdgeIds = allSubjectEdges.stream().map(KnowledgeEdge::getId).collect(Collectors.toSet());

        List<KnowledgeGraphNodeDTO> candidateNodes =
            candidateGraph.getNodes() != null ? candidateGraph.getNodes() : Collections.emptyList();
        List<KnowledgeGraphEdgeDTO> candidateEdges =
            candidateGraph.getEdges() != null ? candidateGraph.getEdges() : Collections.emptyList();

        for (KnowledgeGraphNodeDTO nodeDto : candidateNodes) {
            if (nodeDto.getId() != null && nodeDto.getId() > 0) {
                if (!allSubjectNodeIds.contains(nodeDto.getId())) {
                    throw new BadRequestAlertException(
                        "Node with ID " + nodeDto.getId() + " does not belong to subject " + subjectId,
                        ENTITY_NAME,
                        "crossSubjectNode"
                    );
                }
            }
        }

        for (KnowledgeGraphEdgeDTO edgeDto : candidateEdges) {
            if (edgeDto.getId() != null && edgeDto.getId() > 0) {
                if (!allSubjectEdgeIds.contains(edgeDto.getId())) {
                    if (knowledgeEdgeRepository.existsById(edgeDto.getId())) {
                        throw new BadRequestAlertException(
                            "Edge with ID " + edgeDto.getId() + " does not belong to subject " + subjectId,
                            ENTITY_NAME,
                            "crossSubjectEdge"
                        );
                    } else {
                        throw new BadRequestAlertException("Edge not found with ID: " + edgeDto.getId(), ENTITY_NAME, "edgeNotFound");
                    }
                }
            }
        }

        Set<Long> candidateExistingNodeIds = candidateNodes
            .stream()
            .map(KnowledgeGraphNodeDTO::getId)
            .filter(Objects::nonNull)
            .filter(id -> id > 0)
            .collect(Collectors.toSet());

        List<KnowledgeNode> nodesToDelete = existingNodesInScope
            .stream()
            .filter(n -> !candidateExistingNodeIds.contains(n.getId()))
            .collect(Collectors.toList());
        Set<Long> nodeIdsToDelete = nodesToDelete.stream().map(KnowledgeNode::getId).collect(Collectors.toSet());

        if (!nodeIdsToDelete.isEmpty()) {
            boolean usedInLinks =
                questionKnowledgeLinkRepository != null && questionKnowledgeLinkRepository.existsByKnowledgeNodeIdIn(nodeIdsToDelete);
            boolean usedInProgress =
                studentKnowledgeProgressRepository != null && studentKnowledgeProgressRepository.existsByKnowledgeNodeIdIn(nodeIdsToDelete);
            boolean usedInChapters = chapterRepository != null && chapterRepository.existsAnyLinkByKnowledgeNodeIdIn(nodeIdsToDelete);
            boolean usedInLessons = lessonRepository != null && lessonRepository.existsAnyLinkByKnowledgeNodeIdIn(nodeIdsToDelete);
            if (usedInLinks || usedInProgress || usedInChapters || usedInLessons) {
                throw new BadRequestAlertException(
                    "Không thể xóa đơn vị kiến thức đang được gắn với câu hỏi, bài học hoặc lịch sử học tập của học sinh.",
                    ENTITY_NAME,
                    "nodeInUse"
                );
            }
        }

        Set<Long> candidateExistingEdgeIds = candidateEdges
            .stream()
            .map(KnowledgeGraphEdgeDTO::getId)
            .filter(Objects::nonNull)
            .filter(id -> id > 0)
            .collect(Collectors.toSet());

        // Only reconcile deletions for edges whose both endpoints are in the current scope
        List<KnowledgeEdge> edgesToDelete = allSubjectEdges
            .stream()
            .filter(e -> {
                boolean touchesDeletedNode =
                    nodeIdsToDelete.contains(e.getFromNode().getId()) || nodeIdsToDelete.contains(e.getToNode().getId());
                if (touchesDeletedNode) return true;
                boolean bothInScope = scopeNodeIds.contains(e.getFromNode().getId()) && scopeNodeIds.contains(e.getToNode().getId());
                return bothInScope && !candidateExistingEdgeIds.contains(e.getId());
            })
            .collect(Collectors.toList());

        if (!edgesToDelete.isEmpty()) {
            knowledgeEdgeRepository.deleteAll(edgesToDelete);
            knowledgeEdgeRepository.flush();
        }

        if (!nodesToDelete.isEmpty()) {
            knowledgeNodeRepository.deleteAll(nodesToDelete);
            knowledgeNodeRepository.flush();
        }

        Map<Long, KnowledgeNode> clientToEntityMap = new HashMap<>();
        Map<Long, KnowledgeNode> existingNodeMap = allSubjectNodes.stream().collect(Collectors.toMap(KnowledgeNode::getId, n -> n));
        Map<Long, Grade> gradeCache = new HashMap<>();

        for (KnowledgeGraphNodeDTO nodeDto : candidateNodes) {
            KnowledgeNode node;
            if (nodeDto.getId() != null && nodeDto.getId() > 0) {
                node = existingNodeMap.get(nodeDto.getId());
            } else {
                node = new KnowledgeNode();
                node.setSubject(subject);
            }
            node.setTitle(nodeDto.getTitle().trim());
            node.setType(nodeDto.getType() != null ? nodeDto.getType().trim() : "CONCEPT");
            node.setCode(nodeDto.getCode() != null && !nodeDto.getCode().isBlank() ? nodeDto.getCode().trim() : node.getCode());
            node.setDescription(nodeDto.getDescription() != null ? nodeDto.getDescription() : node.getDescription());
            node.setSemester(nodeDto.getSemester() != null ? nodeDto.getSemester() : node.getSemester());
            node.setOrderIndex(nodeDto.getOrderIndex() != null ? nodeDto.getOrderIndex() : node.getOrderIndex());

            Long targetGradeId = nodeDto.getGradeId() != null ? nodeDto.getGradeId() : gradeScopeId;
            if (targetGradeId != null && gradeRepository != null) {
                Grade g = gradeCache.computeIfAbsent(targetGradeId, gid -> gradeRepository.findById(gid).orElse(null));
                node.setGrade(g);
            } else if (nodeDto.getGradeId() == null && gradeScopeId == null && nodeDto.getId() != null && nodeDto.getId() < 0) {
                node.setGrade(null);
            }

            KnowledgeNode savedNode = knowledgeNodeRepository.save(node);
            clientToEntityMap.put(nodeDto.getId(), savedNode);
        }
        knowledgeNodeRepository.flush();

        Map<Long, KnowledgeEdge> existingEdgeMap = allSubjectEdges
            .stream()
            .filter(e -> !edgesToDelete.contains(e))
            .collect(Collectors.toMap(KnowledgeEdge::getId, e -> e, (a, b) -> a));

        List<KnowledgeEdge> savedEdges = new ArrayList<>();
        for (KnowledgeGraphEdgeDTO edgeDto : candidateEdges) {
            KnowledgeNode fromNode = clientToEntityMap.get(edgeDto.getFromNodeId());
            KnowledgeNode toNode = clientToEntityMap.get(edgeDto.getToNodeId());
            if (fromNode == null || toNode == null) {
                throw new BadRequestAlertException("Resolved edge endpoints cannot be null", ENTITY_NAME, "edgeEndpointsNull");
            }
            String normalizedRel = normalizeRelationType(edgeDto.getRelationType());

            KnowledgeEdge edge;
            if (edgeDto.getId() != null && edgeDto.getId() > 0) {
                edge = existingEdgeMap.get(edgeDto.getId());
                if (edge == null) {
                    throw new BadRequestAlertException(
                        "Edge with ID " + edgeDto.getId() + " does not belong to subject " + subjectId,
                        ENTITY_NAME,
                        "crossSubjectEdge"
                    );
                }
                edge.setFromNode(fromNode);
                edge.setToNode(toNode);
                edge.setRelationType(normalizedRel);
            } else {
                edge = new KnowledgeEdge();
                edge.setFromNode(fromNode);
                edge.setToNode(toNode);
                edge.setRelationType(normalizedRel);
            }
            savedEdges.add(knowledgeEdgeRepository.save(edge));
        }
        knowledgeEdgeRepository.flush();

        // Construct saved response DTO with stable persistent IDs
        Map<Long, List<Long>> parentIdsByChild = new HashMap<>();
        for (KnowledgeEdge e : savedEdges) {
            if (KnowledgeGraphEdgeDTO.RELATION_TYPE_CONTAINS.equals(normalizeRelationType(e.getRelationType()))) {
                parentIdsByChild.computeIfAbsent(e.getToNode().getId(), k -> new ArrayList<>()).add(e.getFromNode().getId());
            }
        }

        KnowledgeGraphDTO savedGraph = new KnowledgeGraphDTO(subject.getId(), subject.getName(), subject.getDescription());
        savedGraph.setGradeId(gradeScopeId);
        List<KnowledgeGraphNodeDTO> savedNodeDTOs = candidateNodes
            .stream()
            .map(dto -> {
                KnowledgeNode persisted = clientToEntityMap.get(dto.getId());
                KnowledgeGraphNodeDTO out = toNodeDto(persisted, subject.getId());
                out.setParentNodeIds(parentIdsByChild.getOrDefault(persisted.getId(), List.of()));
                return out;
            })
            .collect(Collectors.toList());

        List<KnowledgeGraphEdgeDTO> savedEdgeDTOs = savedEdges
            .stream()
            .map(e -> new KnowledgeGraphEdgeDTO(e.getId(), e.getFromNode().getId(), e.getToNode().getId(), e.getRelationType()))
            .collect(Collectors.toList());

        savedGraph.setNodes(savedNodeDTOs);
        savedGraph.setEdges(savedEdgeDTOs);
        return savedGraph;
    }

    @Override
    @Transactional
    public KnowledgeGraphDTO syncSgkToGraph(Long subjectId, Long gradeId) {
        if (subjectId == null) {
            throw new BadRequestAlertException("Subject ID cannot be null", ENTITY_NAME, "subjectIdRequired");
        }
        Subject subject = subjectRepository
            .findById(subjectId)
            .orElseThrow(() -> new BadRequestAlertException("Subject not found with ID: " + subjectId, ENTITY_NAME, "subjectNotFound"));

        if (sgkCurriculumCatalog != null && gradeRepository != null) {
            List<Grade> targetGrades =
                gradeId != null
                    ? gradeRepository.findById(gradeId).map(List::of).orElse(List.of())
                    : gradeRepository.findAllByOrderByLevelAsc();
            for (Grade grade : targetGrades) {
                syncSgkForSubjectAndGrade(subject, grade);
            }
        }
        return loadGraph(subjectId, gradeId);
    }

    /**
     * Ensures standard SGK TOPIC and LESSON nodes (and CONTAINS edges) exist for a given course's Subject & Grade.
     */
    @Transactional
    public void ensureSgkNodesForCourse(Course course) {
        if (course == null || course.getSubject() == null || course.getGrade() == null) return;
        if (sgkCurriculumCatalog == null) return;
        List<KnowledgeNode> existing = knowledgeNodeRepository.findAllWithSubjectAndGradeBySubjectIdAndGradeId(
            course.getSubject().getId(),
            course.getGrade().getId()
        );
        boolean hasSgkNodes = existing
            .stream()
            .anyMatch(n -> "TOPIC".equalsIgnoreCase(n.getType()) || "LESSON".equalsIgnoreCase(n.getType()));
        if (!hasSgkNodes) {
            syncSgkForSubjectAndGrade(course.getSubject(), course.getGrade());
        }
    }

    @Transactional
    public void syncSgkForSubjectAndGrade(Subject subject, Grade grade) {
        if (subject == null || grade == null || grade.getLevel() == null || sgkCurriculumCatalog == null) return;
        List<SgkCurriculumCatalog.SgkSemesterChapter> chapters = sgkCurriculumCatalog.getCurriculumWithSemesters(subject, grade.getLevel());
        if (chapters.isEmpty()) return;

        String subjectKey = sgkCurriculumCatalog.resolveSubjectKey(subject).toUpperCase();
        int orderCounter = 1;

        for (int chIdx = 0; chIdx < chapters.size(); chIdx++) {
            var ch = chapters.get(chIdx);
            String topicCode = "SGK_" + subjectKey + "_G" + grade.getLevel() + "_C" + (chIdx + 1);
            KnowledgeNode topicNode = upsertSgkNode(topicCode, ch.title(), "TOPIC", subject, grade, ch.semester(), orderCounter++);

            for (int lsIdx = 0; lsIdx < ch.lessonTitles().size(); lsIdx++) {
                String lsTitle = ch.lessonTitles().get(lsIdx);
                String lessonCode = "SGK_" + subjectKey + "_G" + grade.getLevel() + "_C" + (chIdx + 1) + "_L" + (lsIdx + 1);
                KnowledgeNode lessonNode = upsertSgkNode(lessonCode, lsTitle, "LESSON", subject, grade, ch.semester(), orderCounter++);

                if (
                    !knowledgeEdgeRepository.existsByFromNodeIdAndToNodeIdAndRelationType(
                        topicNode.getId(),
                        lessonNode.getId(),
                        KnowledgeGraphEdgeDTO.RELATION_TYPE_CONTAINS
                    )
                ) {
                    knowledgeEdgeRepository.save(
                        new KnowledgeEdge()
                            .fromNode(topicNode)
                            .toNode(lessonNode)
                            .relationType(KnowledgeGraphEdgeDTO.RELATION_TYPE_CONTAINS)
                    );
                }
            }
        }
        knowledgeNodeRepository.flush();
        knowledgeEdgeRepository.flush();
    }

    private KnowledgeNode upsertSgkNode(
        String code,
        String title,
        String type,
        Subject subject,
        Grade grade,
        Integer semester,
        int orderIndex
    ) {
        KnowledgeNode node = knowledgeNodeRepository
            .findFirstByCode(code)
            .orElseGet(() ->
                knowledgeNodeRepository
                    .findFirstBySubjectIdAndGradeIdAndTitleIgnoreCase(subject.getId(), grade.getId(), title)
                    .orElseGet(KnowledgeNode::new)
            );
        node.setCode(code);
        node.setTitle(title);
        node.setType(type);
        node.setSubject(subject);
        node.setGrade(grade);
        node.setSemester(semester);
        node.setOrderIndex(orderIndex);
        return knowledgeNodeRepository.save(node);
    }

    private KnowledgeGraphNodeDTO toNodeDto(KnowledgeNode n, Long subjectId) {
        Grade g = n.getGrade();
        return new KnowledgeGraphNodeDTO(
            n.getId(),
            n.getTitle(),
            n.getType(),
            subjectId,
            g != null ? g.getId() : null,
            g != null ? g.getName() : null,
            g != null ? g.getLevel() : null,
            n.getSemester(),
            n.getCode(),
            n.getDescription(),
            n.getOrderIndex()
        );
    }

    private String normalizeRelationType(String rel) {
        if (rel != null && rel.equalsIgnoreCase(KnowledgeGraphEdgeDTO.RELATION_TYPE_CONTAINS)) {
            return KnowledgeGraphEdgeDTO.RELATION_TYPE_CONTAINS;
        }
        return KnowledgeGraphEdgeDTO.RELATION_TYPE_PREREQUISITE;
    }

    private void detectCycles(List<KnowledgeGraphNodeDTO> nodes, List<KnowledgeGraphEdgeDTO> edges, String messagePrefix) {
        if (edges.isEmpty()) return;
        Map<Long, String> nodeTitleMap = nodes
            .stream()
            .filter(n -> n.getId() != null)
            .collect(
                Collectors.toMap(KnowledgeGraphNodeDTO::getId, n -> n.getTitle() != null ? n.getTitle() : "Node #" + n.getId(), (a, b) -> a)
            );

        Map<Long, List<Long>> adj = new LinkedHashMap<>();
        for (KnowledgeGraphNodeDTO node : nodes) {
            if (node.getId() != null) {
                adj.put(node.getId(), new ArrayList<>());
            }
        }
        for (KnowledgeGraphEdgeDTO edge : edges) {
            List<Long> neighbors = adj.get(edge.getFromNodeId());
            if (neighbors != null) {
                neighbors.add(edge.getToNodeId());
            }
        }

        Map<Long, Integer> state = new HashMap<>(); // 0: UNVISITED, 1: VISITING, 2: VISITED
        Map<Long, Long> parent = new HashMap<>();

        for (KnowledgeGraphNodeDTO node : nodes) {
            Long startId = node.getId();
            if (startId != null && state.getOrDefault(startId, 0) == 0) {
                List<Long> cycle = dfsCycle(startId, adj, state, parent);
                if (cycle != null && !cycle.isEmpty()) {
                    String cyclePath = cycle
                        .stream()
                        .map(id -> nodeTitleMap.getOrDefault(id, "Node #" + id))
                        .collect(Collectors.joining(" -> "));

                    LOG.warn("Cycle detected in knowledge graph: {}", cyclePath);
                    throw new GraphCycleException(messagePrefix + cyclePath, cyclePath, cycle);
                }
            }
        }
    }

    private List<Long> dfsCycle(Long u, Map<Long, List<Long>> adj, Map<Long, Integer> state, Map<Long, Long> parent) {
        state.put(u, 1); // VISITING
        for (Long v : adj.getOrDefault(u, Collections.emptyList())) {
            Integer vState = state.getOrDefault(v, 0);
            if (vState == 1) {
                List<Long> cycle = new ArrayList<>();
                cycle.add(v);
                Long curr = u;
                while (curr != null && !curr.equals(v)) {
                    cycle.add(curr);
                    curr = parent.get(curr);
                }
                cycle.add(v);
                Collections.reverse(cycle);
                return cycle;
            } else if (vState == 0) {
                parent.put(v, u);
                List<Long> cycle = dfsCycle(v, adj, state, parent);
                if (cycle != null) return cycle;
            }
        }
        state.put(u, 2); // VISITED
        return null;
    }
}
