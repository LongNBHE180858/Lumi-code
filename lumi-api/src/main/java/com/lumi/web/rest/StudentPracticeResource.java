package com.lumi.web.rest;

import com.lumi.service.StudentPracticeService;
import com.lumi.service.dto.APIResponse;
import com.lumi.service.dto.StudentPracticeDTO;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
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
@RequestMapping("/api/student/courses/{courseId}/lessons/{lessonId}/practices")
@PreAuthorize("hasAuthority('ROLE_STUDENT')")
public class StudentPracticeResource {

    @ExceptionHandler({ ConstraintViolationException.class, MethodArgumentTypeMismatchException.class })
    public ResponseEntity<APIResponse<Void>> invalidParameters(Exception exception) {
        APIResponse<Void> response = APIResponse.<Void>builder()
            .status(HttpStatus.BAD_REQUEST.value())
            .code(HttpStatus.BAD_REQUEST.value())
            .message("Tham số yêu cầu không hợp lệ.")
            .build();
        return ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).body(response);
    }

    StudentPracticeService practiceService;

    @Operation(summary = "Get lesson practice overview", description = "Get practice information and latest attempt status")
    @GetMapping("/{examId}")
    public ResponseEntity<APIResponse<StudentPracticeDTO.Overview>> getPracticeOverview(
        @PathVariable @Positive Long courseId,
        @PathVariable @Positive Long lessonId,
        @PathVariable @Positive Long examId
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(
                APIResponse.<StudentPracticeDTO.Overview>builder()
                    .status(HttpStatus.OK.value())
                    .code(1000)
                    .message("Lấy thông tin bài luyện tập thành công")
                    .data(practiceService.getPracticeOverview(courseId, lessonId, examId))
                    .build()
            );
    }

    @Operation(summary = "Start lesson practice attempt", description = "Start a new attempt or resume active attempt for practice exam")
    @PostMapping("/{examId}/attempts")
    public ResponseEntity<APIResponse<StudentPracticeDTO.AttemptView>> startPracticeAttempt(
        @PathVariable @Positive Long courseId,
        @PathVariable @Positive Long lessonId,
        @PathVariable @Positive Long examId
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(
                APIResponse.<StudentPracticeDTO.AttemptView>builder()
                    .status(HttpStatus.OK.value())
                    .code(1000)
                    .message("Bắt đầu bài luyện tập thành công")
                    .data(practiceService.startPracticeAttempt(courseId, lessonId, examId))
                    .build()
            );
    }

    @Operation(summary = "Save practice draft answers", description = "Save student draft choices during practice attempt")
    @PutMapping("/{examId}/attempts/{attemptId}/answers")
    public ResponseEntity<APIResponse<StudentPracticeDTO.SaveDraftResponse>> savePracticeDraft(
        @PathVariable @Positive Long courseId,
        @PathVariable @Positive Long lessonId,
        @PathVariable @Positive Long examId,
        @PathVariable @Positive Long attemptId,
        @Valid @RequestBody StudentPracticeDTO.SaveDraftRequest request
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(
                APIResponse.<StudentPracticeDTO.SaveDraftResponse>builder()
                    .status(HttpStatus.OK.value())
                    .code(1000)
                    .message("Lưu nháp câu trả lời thành công")
                    .data(practiceService.savePracticeDraft(courseId, lessonId, examId, attemptId, request))
                    .build()
            );
    }

    @Operation(
        summary = "Check practice question answer",
        description = "Check single question answer, get immediate correctness, explanation, and similar questions if wrong"
    )
    @PostMapping("/{examId}/attempts/{attemptId}/questions/{questionId}/check")
    public ResponseEntity<APIResponse<StudentPracticeDTO.CheckQuestionResponse>> checkQuestion(
        @PathVariable @Positive Long courseId,
        @PathVariable @Positive Long lessonId,
        @PathVariable @Positive Long examId,
        @PathVariable @Positive Long attemptId,
        @PathVariable @Positive Long questionId,
        @Valid @RequestBody StudentPracticeDTO.CheckQuestionRequest request
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(
                APIResponse.<StudentPracticeDTO.CheckQuestionResponse>builder()
                    .status(HttpStatus.OK.value())
                    .code(1000)
                    .message("Kiểm tra câu trả lời thành công")
                    .data(practiceService.checkQuestion(courseId, lessonId, examId, attemptId, questionId, request))
                    .build()
            );
    }

    @Operation(summary = "Submit practice attempt", description = "Submit practice attempt and receive score, status, and feedback")
    @PostMapping("/{examId}/attempts/{attemptId}/submit")
    public ResponseEntity<APIResponse<StudentPracticeDTO.ResultView>> submitPractice(
        @PathVariable @Positive Long courseId,
        @PathVariable @Positive Long lessonId,
        @PathVariable @Positive Long examId,
        @PathVariable @Positive Long attemptId,
        @Valid @RequestBody(required = false) StudentPracticeDTO.SubmitRequest request
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(
                APIResponse.<StudentPracticeDTO.ResultView>builder()
                    .status(HttpStatus.OK.value())
                    .code(1000)
                    .message("Nộp bài luyện tập thành công")
                    .data(practiceService.submitPractice(courseId, lessonId, examId, attemptId, request))
                    .build()
            );
    }

    @Operation(summary = "Get practice attempt result", description = "Get graded feedback and score of a completed practice attempt")
    @GetMapping("/{examId}/attempts/{attemptId}/result")
    public ResponseEntity<APIResponse<StudentPracticeDTO.ResultView>> getPracticeResult(
        @PathVariable @Positive Long courseId,
        @PathVariable @Positive Long lessonId,
        @PathVariable @Positive Long examId,
        @PathVariable @Positive Long attemptId
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(
                APIResponse.<StudentPracticeDTO.ResultView>builder()
                    .status(HttpStatus.OK.value())
                    .code(1000)
                    .message("Lấy kết quả bài luyện tập thành công")
                    .data(practiceService.getPracticeResult(courseId, lessonId, examId, attemptId))
                    .build()
            );
    }
}
