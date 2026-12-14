package com.lumi.web.rest;

import com.lumi.service.ParentPracticeService;
import com.lumi.service.dto.APIResponse;
import com.lumi.service.dto.ParentPracticeDTO;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.util.List;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
@Validated
@RequestMapping("/api/roadmap/parent-practices")
@PreAuthorize("hasAnyAuthority('ROLE_STUDENT', 'ROLE_PARENT')")
public class ParentPracticeResource {

    ParentPracticeService parentPracticeService;

    @Operation(summary = "List knowledge tags for a subject to assign practice")
    @GetMapping("/tags")
    public ResponseEntity<APIResponse<List<ParentPracticeDTO.TagOption>>> listTags(@RequestParam @Positive Long subjectId) {
        return ok("Lấy danh sách đơn vị kiến thức thành công", parentPracticeService.listSubjectTags(subjectId));
    }

    @Operation(summary = "Search multiple-choice questions from question bank by knowledge tags using cursor pagination")
    @GetMapping("/question-bank")
    public ResponseEntity<APIResponse<ParentPracticeDTO.BankQuestionPage>> searchQuestionBank(
        @RequestParam(required = false) @Positive Long subjectId,
        @RequestParam(required = false) List<Long> nodeIds,
        @RequestParam(required = false) String difficultyTier,
        @RequestParam(required = false) String keyword,
        @RequestParam(required = false) @Positive Long lastId,
        @RequestParam(required = false, defaultValue = "20") Integer size
    ) {
        return ok(
            "Tìm câu hỏi ngân hàng thành công",
            parentPracticeService.searchQuestionBank(subjectId, nodeIds, difficultyTier, keyword, lastId, size)
        );
    }

    @Operation(summary = "Get deduplicated similar questions for a question group")
    @GetMapping("/question-bank/similar")
    public ResponseEntity<APIResponse<List<ParentPracticeDTO.BankQuestionItem>>> getSimilarQuestions(@RequestParam List<Long> questionIds) {
        return ok("Lấy danh sách câu hỏi tương tự thành công", parentPracticeService.getSimilarQuestions(questionIds));
    }

    @Operation(summary = "Upload an image for a parent manual question to cloud storage")
    @PostMapping(value = "/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('ROLE_PARENT')")
    public ResponseEntity<APIResponse<ParentPracticeDTO.UploadedImageResponse>> uploadQuestionImage(
        @RequestParam("file") MultipartFile file
    ) {
        return ok("Tải ảnh câu hỏi lên cloud thành công", parentPracticeService.uploadQuestionImage(file));
    }

    @Operation(summary = "Create a parent-assigned practice quiz for a linked child")
    @PostMapping
    @PreAuthorize("hasAuthority('ROLE_PARENT')")
    public ResponseEntity<APIResponse<ParentPracticeDTO.PracticeSummary>> createPractice(
        @Valid @RequestBody ParentPracticeDTO.CreatePracticeRequest request
    ) {
        return ok("Giao bài luyện tập thành công", parentPracticeService.createParentPractice(request));
    }

    @Operation(summary = "Get parent-assigned practice data for editing")
    @GetMapping("/{examId}/edit")
    @PreAuthorize("hasAuthority('ROLE_PARENT')")
    public ResponseEntity<APIResponse<ParentPracticeDTO.EditPracticeResponse>> getPracticeForEdit(@PathVariable @Positive Long examId) {
        return ok("Lấy dữ liệu chỉnh sửa bài tập thành công", parentPracticeService.getPracticeForEdit(examId));
    }

    @Operation(summary = "Update a parent-assigned practice quiz before student attempts")
    @PutMapping("/{examId}")
    @PreAuthorize("hasAuthority('ROLE_PARENT')")
    public ResponseEntity<APIResponse<ParentPracticeDTO.PracticeSummary>> updatePractice(
        @PathVariable @Positive Long examId,
        @Valid @RequestBody ParentPracticeDTO.CreatePracticeRequest request
    ) {
        return ok("Cập nhật bài luyện tập thành công", parentPracticeService.updateParentPractice(examId, request));
    }

    @Operation(summary = "List parent-assigned practice quizzes for a student")
    @GetMapping
    public ResponseEntity<APIResponse<List<ParentPracticeDTO.PracticeSummary>>> listPractices(
        @RequestParam(required = false) @Positive Long studentId,
        @RequestParam(required = false) @Positive Long subjectId
    ) {
        return ok("Lấy danh sách bài luyện tập thành công", parentPracticeService.listPractices(studentId, subjectId));
    }

    @Operation(summary = "Get parent-assigned practice detail or latest submission result")
    @GetMapping("/{examId}")
    public ResponseEntity<APIResponse<ParentPracticeDTO.PracticeDetailResponse>> getPracticeDetail(
        @PathVariable @Positive Long examId,
        @RequestParam(required = false, defaultValue = "QUIZ") String mode
    ) {
        return ok("Lấy chi tiết bài luyện tập thành công", parentPracticeService.getPracticeDetail(examId, mode));
    }

    @Operation(summary = "Submit student answers for a parent-assigned practice quiz")
    @PostMapping("/{examId}/submit")
    @PreAuthorize("hasAuthority('ROLE_STUDENT')")
    public ResponseEntity<APIResponse<ParentPracticeDTO.PracticeDetailResponse>> submitPractice(
        @PathVariable @Positive Long examId,
        @Valid @RequestBody ParentPracticeDTO.SubmitPracticeRequest request
    ) {
        return ok("Nộp bài luyện tập thành công", parentPracticeService.submitPractice(examId, request));
    }

    private <T> ResponseEntity<APIResponse<T>> ok(String message, T data) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(APIResponse.<T>builder().status(HttpStatus.OK.value()).code(1000).message(message).data(data).build());
    }
}
