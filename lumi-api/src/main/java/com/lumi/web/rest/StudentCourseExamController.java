package com.lumi.web.rest;

import com.lumi.service.StudentCourseExamService;
import com.lumi.service.dto.APIResponse;
import com.lumi.service.dto.StudentCourseExamAnswerRequestDTO;
import com.lumi.service.dto.StudentCourseExamAnswerResponseDTO;
import com.lumi.service.dto.StudentCourseExamAttemptResponseDTO;
import com.lumi.service.dto.StudentCourseExamOverviewResponseDTO;
import com.lumi.service.dto.StudentCourseExamResultResponseDTO;
import com.lumi.service.dto.StudentCourseExamSubmitRequestDTO;
import com.lumi.service.dto.StudentCourseExamSubmitResponseDTO;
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
@RequestMapping("/api/student/courses/{courseId}/exams")
@PreAuthorize("hasAuthority('ROLE_STUDENT')")
public class StudentCourseExamController {

    StudentCourseExamService service;

    @ExceptionHandler({ ConstraintViolationException.class, MethodArgumentTypeMismatchException.class })
    public ResponseEntity<APIResponse<Void>> invalidParameters(Exception exception) {
        return ResponseEntity.badRequest()
            .cacheControl(CacheControl.noStore())
            .body(
                APIResponse.<Void>builder()
                    .status(HttpStatus.BAD_REQUEST.value())
                    .code(400)
                    .message("Tham số yêu cầu không hợp lệ.")
                    .build()
            );
    }

    @Operation(
        summary = "Get course exam overview",
        description = "Check learning access and show exam eligibility without creating an attempt"
    )
    @GetMapping("/{examId}")
    public ResponseEntity<APIResponse<StudentCourseExamOverviewResponseDTO>> getOverview(
        @PathVariable @Positive Long courseId,
        @PathVariable @Positive Long examId
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(
                APIResponse.<StudentCourseExamOverviewResponseDTO>builder()
                    .status(HttpStatus.OK.value())
                    .code(1000)
                    .message("Lấy thông tin bài kiểm tra thành công")
                    .data(service.getOverview(courseId, examId))
                    .build()
            );
    }

    @Operation(
        summary = "Start or resume course exam",
        description = "Create one attempt or resume its immutable presentation within the original deadline"
    )
    @PostMapping("/{examId}/attempts")
    public ResponseEntity<APIResponse<StudentCourseExamAttemptResponseDTO>> startAttempt(
        @PathVariable @Positive Long courseId,
        @PathVariable @Positive Long examId
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(
                APIResponse.<StudentCourseExamAttemptResponseDTO>builder()
                    .status(HttpStatus.OK.value())
                    .code(1000)
                    .message("Mở lượt làm bài kiểm tra thành công")
                    .data(service.startAttempt(courseId, examId))
                    .build()
            );
    }

    @Operation(
        summary = "Save course exam answer",
        description = "Save one answer against the attempt snapshot and rowVersion within the original deadline, without grading"
    )
    @PutMapping("/{examId}/attempts/{attemptId}/answers")
    public ResponseEntity<APIResponse<StudentCourseExamAnswerResponseDTO>> saveAnswer(
        @PathVariable @Positive Long courseId,
        @PathVariable @Positive Long examId,
        @PathVariable @Positive Long attemptId,
        @Valid @RequestBody StudentCourseExamAnswerRequestDTO request
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(
                APIResponse.<StudentCourseExamAnswerResponseDTO>builder()
                    .status(HttpStatus.OK.value())
                    .code(1000)
                    .message("Lưu đáp án bài kiểm tra thành công")
                    .data(service.saveAnswer(courseId, examId, attemptId, request))
                    .build()
            );
    }

    @Operation(
        summary = "Get course exam result",
        description = "Show original-scale scores and snapshot feedback only after their release times"
    )
    @GetMapping("/{examId}/attempts/{attemptId}/result")
    public ResponseEntity<APIResponse<StudentCourseExamResultResponseDTO>> getResult(
        @PathVariable @Positive Long courseId,
        @PathVariable @Positive Long examId,
        @PathVariable @Positive Long attemptId
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(
                APIResponse.<StudentCourseExamResultResponseDTO>builder()
                    .status(HttpStatus.OK.value())
                    .code(1000)
                    .message("Lấy kết quả bài kiểm tra thành công")
                    .data(service.getResult(courseId, examId, attemptId))
                    .build()
            );
    }

    @Operation(
        summary = "Submit course exam",
        description = "Grade saved answers against the immutable snapshot once; return a submission receipt without releasing scores or solutions"
    )
    @PostMapping("/{examId}/attempts/{attemptId}/submit")
    public ResponseEntity<APIResponse<StudentCourseExamSubmitResponseDTO>> submitAttempt(
        @PathVariable @Positive Long courseId,
        @PathVariable @Positive Long examId,
        @PathVariable @Positive Long attemptId,
        @Valid @RequestBody StudentCourseExamSubmitRequestDTO request
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(
                APIResponse.<StudentCourseExamSubmitResponseDTO>builder()
                    .status(HttpStatus.OK.value())
                    .code(1000)
                    .message("Nộp bài kiểm tra thành công")
                    .data(service.submitAttempt(courseId, examId, attemptId, request))
                    .build()
            );
    }
}
