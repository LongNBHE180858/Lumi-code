package com.lumi.web.rest;

import com.lumi.service.ParentPracticeAssignmentService;
import com.lumi.service.dto.APIResponse;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/parent/children/{studentId}/classes/{classId}")
@PreAuthorize("hasAuthority('ROLE_PARENT')")
public class ParentPracticeAssignmentResource {

    private final ParentPracticeAssignmentService service;

    public ParentPracticeAssignmentResource(ParentPracticeAssignmentService service) {
        this.service = service;
    }

    private <T> ResponseEntity<APIResponse<T>> ok(HttpStatus status, T data) {
        return ResponseEntity.status(status).body(
            APIResponse.<T>builder().status(status.value()).code(1000).message("Thành công").data(data).build()
        );
    }

    @Operation(summary = "Lấy danh sách kho luyện tập và chủ đề khả dụng trong lớp cho con")
    @GetMapping("/practice-suggestions")
    public ResponseEntity<APIResponse<ParentPracticeAssignmentService.PracticeSuggestionsView>> suggestions(
        @PathVariable Long studentId,
        @PathVariable Long classId,
        @RequestParam(required = false) Long bankId
    ) {
        return ok(HttpStatus.OK, service.suggestions(studentId, classId, bankId));
    }

    @Operation(summary = "Phụ huynh giao bài luyện tập cho con trong lớp")
    @PostMapping("/practice-assignments")
    public ResponseEntity<APIResponse<ParentPracticeAssignmentService.ParentPracticeAssignmentView>> create(
        @PathVariable Long studentId,
        @PathVariable Long classId,
        @Valid @RequestBody ParentPracticeAssignmentService.CreatePracticeAssignmentRequest input
    ) {
        return ok(HttpStatus.CREATED, service.createPracticeAssignment(studentId, classId, input));
    }

    @Operation(summary = "Danh sách bài luyện tập phụ huynh đã giao cho con trong lớp")
    @GetMapping("/practice-assignments")
    public ResponseEntity<APIResponse<List<ParentPracticeAssignmentService.ParentPracticeAssignmentView>>> list(
        @PathVariable Long studentId,
        @PathVariable Long classId
    ) {
        return ok(HttpStatus.OK, service.listPracticeAssignments(studentId, classId));
    }
}
