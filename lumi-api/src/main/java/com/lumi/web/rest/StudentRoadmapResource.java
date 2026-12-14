package com.lumi.web.rest;

import com.lumi.service.StudentRoadmapService;
import com.lumi.service.dto.APIResponse;
import com.lumi.service.dto.StudentRoadmapDTO;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.time.LocalDate;
import java.util.List;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestController
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
@Validated
@RequestMapping("/api/roadmap")
@PreAuthorize("hasAnyAuthority('ROLE_STUDENT', 'ROLE_PARENT')")
public class StudentRoadmapResource {

    StudentRoadmapService roadmapService;

    @ExceptionHandler({ ConstraintViolationException.class, MethodArgumentTypeMismatchException.class })
    public ResponseEntity<APIResponse<Void>> invalidParameters(Exception exception) {
        APIResponse<Void> response = APIResponse.<Void>builder()
            .status(HttpStatus.BAD_REQUEST.value())
            .code(HttpStatus.BAD_REQUEST.value())
            .message("Tham số yêu cầu không hợp lệ.")
            .build();
        return ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).body(response);
    }

    @Operation(
        summary = "Get roadmap viewer context",
        description = "Returns viewer role, linked students (for parent), and available subjects"
    )
    @GetMapping("/context")
    public ResponseEntity<APIResponse<StudentRoadmapDTO.RoadmapContextResponse>> getContext(
        @RequestParam(required = false) @Positive Long studentId
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(
                APIResponse.<StudentRoadmapDTO.RoadmapContextResponse>builder()
                    .status(HttpStatus.OK.value())
                    .code(1000)
                    .message("Lấy ngữ cảnh lộ trình thành công")
                    .data(roadmapService.getRoadmapContext(studentId))
                    .build()
            );
    }

    @Operation(
        summary = "Get knowledge mastery tree (Grade 1-9 -> Semester 1-2 -> Chapter -> Tag)",
        description = "Returns hierarchical mastery progress across grades, semesters, chapters, and knowledge tags"
    )
    @GetMapping("/tree")
    public ResponseEntity<APIResponse<StudentRoadmapDTO.RoadmapTreeResponse>> getTree(
        @RequestParam @Positive Long subjectId,
        @RequestParam(required = false) @Positive Long studentId
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(
                APIResponse.<StudentRoadmapDTO.RoadmapTreeResponse>builder()
                    .status(HttpStatus.OK.value())
                    .code(1000)
                    .message("Lấy cây lộ trình kiến thức thành công")
                    .data(roadmapService.getRoadmapTree(subjectId, studentId))
                    .build()
            );
    }

    @Operation(
        summary = "Get knowledge tag detail & related lessons",
        description = "Returns detailed difficulty breakdown and published courses/lessons linked to a knowledge tag"
    )
    @GetMapping("/nodes/{nodeId}/detail")
    public ResponseEntity<APIResponse<StudentRoadmapDTO.TagDetailResponse>> getTagDetail(
        @PathVariable @Positive Long nodeId,
        @RequestParam(required = false) @Positive Long studentId
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(
                APIResponse.<StudentRoadmapDTO.TagDetailResponse>builder()
                    .status(HttpStatus.OK.value())
                    .code(1000)
                    .message("Lấy chi tiết đơn vị kiến thức thành công")
                    .data(roadmapService.getTagDetail(nodeId, studentId))
                    .build()
            );
    }

    @Operation(
        summary = "Analyze student roadmap & recommend learning steps",
        description = "Generates AI diagnostic insights and prioritized study recommendations from student knowledge progress"
    )
    @PostMapping("/ai-analysis")
    public ResponseEntity<APIResponse<StudentRoadmapDTO.AiRoadmapAnalysisResponse>> analyzeRoadmap(
        @Valid @RequestBody StudentRoadmapDTO.AiRoadmapAnalysisRequest request
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(
                APIResponse.<StudentRoadmapDTO.AiRoadmapAnalysisResponse>builder()
                    .status(HttpStatus.OK.value())
                    .code(1000)
                    .message("Phân tích lộ trình học tập thành công")
                    .data(roadmapService.analyzeRoadmap(request))
                    .build()
            );
    }

    @Operation(
        summary = "Get saved AI roadmap analysis history",
        description = "Returns saved AI roadmap analyses for a student and subject, optionally filtered by DAY, WEEK, MONTH, YEAR, or ALL"
    )
    @GetMapping("/ai-analysis/history")
    public ResponseEntity<APIResponse<List<StudentRoadmapDTO.AiRoadmapAnalysisResponse>>> getAnalysisHistory(
        @RequestParam @Positive Long subjectId,
        @RequestParam(required = false) @Positive Long studentId,
        @RequestParam(required = false, defaultValue = "ALL") String period,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(
                APIResponse.<List<StudentRoadmapDTO.AiRoadmapAnalysisResponse>>builder()
                    .status(HttpStatus.OK.value())
                    .code(1000)
                    .message("Lấy lịch sử phân tích lộ trình thành công")
                    .data(roadmapService.getAnalysisHistory(subjectId, studentId, period, date))
                    .build()
            );
    }
}
