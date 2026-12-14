package com.lumi.web.rest;

import com.lumi.service.ai.exam.ClassAiExamService;
import com.lumi.service.dto.APIResponse;
import com.lumi.service.dto.studyClass.ClassAiExamDTO;
import com.lumi.service.dto.studyClass.ClassExamDTO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/instructor/classes/{classId}/ai-exams")
@PreAuthorize("hasAuthority('ROLE_INSTRUCTOR')")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "lumi.ai.exam.enabled", havingValue = "true")
public class ClassAiExamResource {

    private final ClassAiExamService service;

    @GetMapping("/sources")
    public ResponseEntity<APIResponse<ClassAiExamDTO.Sources>> sources(@PathVariable Long classId) {
        return result(HttpStatus.OK, service.sources(classId));
    }

    @PostMapping(value = "/generate", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<APIResponse<ClassAiExamDTO.Review>> generate(
        @PathVariable Long classId,
        @Valid @RequestPart("request") ClassAiExamDTO.GenerateRequest input,
        @RequestPart(value = "file", required = false) MultipartFile file
    ) {
        return result(HttpStatus.CREATED, service.generate(classId, input, file));
    }

    @GetMapping("/{examId}")
    public ResponseEntity<APIResponse<ClassAiExamDTO.Review>> review(@PathVariable Long classId, @PathVariable Long examId) {
        return result(HttpStatus.OK, service.review(classId, examId));
    }

    @PutMapping("/{examId}/questions/{questionId}")
    public ResponseEntity<APIResponse<ClassAiExamDTO.Review>> edit(
        @PathVariable Long classId,
        @PathVariable Long examId,
        @PathVariable Long questionId,
        @Valid @RequestBody ClassAiExamDTO.EditQuestion input
    ) {
        return result(HttpStatus.OK, service.edit(classId, examId, questionId, input));
    }

    @PostMapping("/{examId}/questions/{questionId}/regenerate")
    public ResponseEntity<APIResponse<ClassAiExamDTO.Review>> regenerate(
        @PathVariable Long classId,
        @PathVariable Long examId,
        @PathVariable Long questionId
    ) {
        return result(HttpStatus.OK, service.regenerate(classId, examId, questionId));
    }

    @PostMapping("/{examId}/questions/{questionId}/confirm")
    public ResponseEntity<APIResponse<ClassAiExamDTO.Review>> confirm(
        @PathVariable Long classId,
        @PathVariable Long examId,
        @PathVariable Long questionId
    ) {
        return result(HttpStatus.OK, service.confirm(classId, examId, questionId));
    }

    /** Tạo tiếp các câu còn thiếu của đề nháp. */
    @PostMapping("/{examId}/complete")
    public ResponseEntity<APIResponse<ClassAiExamDTO.Review>> complete(@PathVariable Long classId, @PathVariable Long examId) {
        return result(HttpStatus.OK, service.complete(classId, examId));
    }

    @PostMapping("/{examId}/approve")
    public ResponseEntity<APIResponse<ClassExamDTO.Summary>> approve(
        @PathVariable Long classId,
        @PathVariable Long examId,
        @RequestBody(required = false) ClassAiExamDTO.ApproveRequest input
    ) {
        return result(HttpStatus.OK, service.approve(classId, examId, input));
    }

    @DeleteMapping("/{examId}")
    public ResponseEntity<Void> delete(@PathVariable Long classId, @PathVariable Long examId) {
        service.delete(classId, examId);
        return ResponseEntity.noContent().build();
    }

    private <T> ResponseEntity<APIResponse<T>> result(HttpStatus status, T data) {
        return ResponseEntity.status(status).body(
            APIResponse.<T>builder().status(status.value()).code(1000).message("Thành công").data(data).build()
        );
    }
}
