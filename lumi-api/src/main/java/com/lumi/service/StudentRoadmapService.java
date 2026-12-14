package com.lumi.service;

import com.lumi.service.dto.StudentRoadmapDTO;
import java.time.LocalDate;
import java.util.List;

public interface StudentRoadmapService {
    StudentRoadmapDTO.RoadmapContextResponse getRoadmapContext(Long studentId);

    StudentRoadmapDTO.RoadmapTreeResponse getRoadmapTree(Long subjectId, Long studentId);

    StudentRoadmapDTO.TagDetailResponse getTagDetail(Long nodeId, Long studentId);

    StudentRoadmapDTO.AiRoadmapAnalysisResponse analyzeRoadmap(StudentRoadmapDTO.AiRoadmapAnalysisRequest request);

    List<StudentRoadmapDTO.AiRoadmapAnalysisResponse> getAnalysisHistory(Long subjectId, Long studentId, String period, LocalDate date);
}
