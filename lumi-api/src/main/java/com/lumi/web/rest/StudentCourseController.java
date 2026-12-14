package com.lumi.web.rest;

import com.lumi.service.StudentCourseReviewService;
import com.lumi.service.StudentCourseService;
import com.lumi.service.dto.APIResponse;
import com.lumi.service.dto.PageResponseDTO;
import com.lumi.service.dto.StudentCourseEnrollmentResponseDTO;
import com.lumi.service.dto.StudentCourseLearningResponseDTO;
import com.lumi.service.dto.StudentCourseListItemDTO;
import com.lumi.service.dto.StudentCourseReviewDTO;
import com.lumi.service.dto.StudentCourseReviewRequestDTO;
import com.lumi.service.dto.StudentLessonCompletionResponseDTO;
import com.lumi.service.dto.StudentLessonDetailResponseDTO;
import com.lumi.service.dto.StudentLessonMediaAccessResponseDTO;
import com.lumi.service.dto.StudentLessonPositionRequestDTO;
import com.lumi.service.dto.StudentLessonProgressDTO;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.net.URI;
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
@RequestMapping("/api/student/courses")
@PreAuthorize("hasAuthority('ROLE_STUDENT')")
public class StudentCourseController {

    @ExceptionHandler({ ConstraintViolationException.class, MethodArgumentTypeMismatchException.class })
    public ResponseEntity<APIResponse<Void>> invalidParameters(Exception exception) {
        APIResponse<Void> response = APIResponse.<Void>builder()
            .status(HttpStatus.BAD_REQUEST.value())
            .code(HttpStatus.BAD_REQUEST.value())
            .message("Tham số yêu cầu không hợp lệ.")
            .build();
        return ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).body(response);
    }

    StudentCourseService service;
    StudentCourseReviewService reviewService;

    @Operation(summary = "Get my course review", description = "Get the current student's review and whether they may review the course")
    @GetMapping("/{courseId}/review")
    public ResponseEntity<APIResponse<StudentCourseReviewDTO>> getMyReview(@PathVariable @Positive Long courseId) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(
                APIResponse.<StudentCourseReviewDTO>builder()
                    .status(HttpStatus.OK.value())
                    .code(1000)
                    .message("Lấy đánh giá khóa học thành công")
                    .data(reviewService.getMyReview(courseId))
                    .build()
            );
    }

    @Operation(summary = "Save my course review", description = "Create or update the current student's single review for the course")
    @PutMapping("/{courseId}/review")
    public ResponseEntity<APIResponse<StudentCourseReviewDTO>> saveMyReview(
        @PathVariable @Positive Long courseId,
        @Valid @RequestBody StudentCourseReviewRequestDTO request
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(
                APIResponse.<StudentCourseReviewDTO>builder()
                    .status(HttpStatus.OK.value())
                    .code(1000)
                    .message("Lưu đánh giá khóa học thành công")
                    .data(reviewService.saveMyReview(courseId, request))
                    .build()
            );
    }

    @Operation(summary = "Complete student lesson", description = "Mark a lesson completed once and recalculate current course progress")
    @PutMapping("/{courseId}/lessons/{lessonId}/completion")
    public ResponseEntity<APIResponse<StudentLessonCompletionResponseDTO>> completeLesson(
        @PathVariable @Positive Long courseId,
        @PathVariable @Positive Long lessonId
    ) {
        APIResponse<StudentLessonCompletionResponseDTO> response = APIResponse.<StudentLessonCompletionResponseDTO>builder()
            .status(HttpStatus.OK.value())
            .code(1000)
            .message("Đánh dấu hoàn thành bài học thành công")
            .data(service.completeLesson(courseId, lessonId))
            .build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }

    @Operation(
        summary = "Get student lesson media access",
        description = "Issue a PDF or video URL within the current learning entitlement"
    )
    @GetMapping("/{courseId}/lessons/{lessonId}/media-access")
    public ResponseEntity<APIResponse<StudentLessonMediaAccessResponseDTO>> getMediaAccess(
        @PathVariable @Positive Long courseId,
        @PathVariable @Positive Long lessonId,
        @RequestParam String type,
        @RequestParam(required = false) @Positive Long materialId
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(
                APIResponse.<StudentLessonMediaAccessResponseDTO>builder()
                    .status(HttpStatus.OK.value())
                    .code(1000)
                    .message("Lấy quyền xem nội dung thành công")
                    .data(service.getMediaAccess(courseId, lessonId, type, materialId))
                    .build()
            );
    }

    @Operation(
        summary = "Save student lesson position",
        description = "Save the PDF page or video position and update the last accessed lesson"
    )
    @PutMapping("/{courseId}/lessons/{lessonId}/position")
    public ResponseEntity<APIResponse<StudentLessonProgressDTO>> savePosition(
        @PathVariable @Positive Long courseId,
        @PathVariable @Positive Long lessonId,
        @Valid @RequestBody StudentLessonPositionRequestDTO request
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(
                APIResponse.<StudentLessonProgressDTO>builder()
                    .status(HttpStatus.OK.value())
                    .code(1000)
                    .message("Lưu vị trí học thành công")
                    .data(service.savePosition(courseId, lessonId, request))
                    .build()
            );
    }

    @Operation(summary = "Get course learning workspace", description = "Read the authorized curriculum and current student progress")
    @GetMapping("/{courseId}/learning")
    public ResponseEntity<APIResponse<StudentCourseLearningResponseDTO>> getLearning(@PathVariable("courseId") @Positive Long courseId) {
        APIResponse<StudentCourseLearningResponseDTO> response = APIResponse.<StudentCourseLearningResponseDTO>builder()
            .status(HttpStatus.OK.value())
            .code(1000)
            .message("Lấy nội dung học khóa học thành công")
            .data(service.getLearning(courseId))
            .build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }

    @Operation(summary = "Get student lesson", description = "Read lesson metadata and saved position without changing progress")
    @GetMapping("/{courseId}/lessons/{lessonId}")
    public ResponseEntity<APIResponse<StudentLessonDetailResponseDTO>> getLesson(
        @PathVariable("courseId") @Positive Long courseId,
        @PathVariable("lessonId") @Positive Long lessonId
    ) {
        APIResponse<StudentLessonDetailResponseDTO> response = APIResponse.<StudentLessonDetailResponseDTO>builder()
            .status(HttpStatus.OK.value())
            .code(1000)
            .message("Lấy nội dung bài học thành công")
            .data(service.getLesson(courseId, lessonId))
            .build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }

    @Operation(summary = "Get my courses", description = "Get paginated enrollments of the current student")
    @GetMapping
    public ResponseEntity<APIResponse<PageResponseDTO<StudentCourseListItemDTO>>> list(
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "6") @Min(1) @Max(50) int size,
        @RequestParam(required = false) @Size(max = 255) String keyword,
        @RequestParam(required = false) @Positive Long subjectId,
        @RequestParam(required = false) @Positive Long gradeId,
        @RequestParam(required = false) @Pattern(regexp = "NOT_STARTED|IN_PROGRESS|COMPLETED") String learningStatus
    ) {
        APIResponse<PageResponseDTO<StudentCourseListItemDTO>> response = APIResponse.<PageResponseDTO<StudentCourseListItemDTO>>builder()
            .code(1000)
            .status(HttpStatus.OK.value())
            .message("Lấy khóa học của tôi thành công")
            .data(service.list(page, size, keyword, subjectId, gradeId, learningStatus))
            .build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }

    @Operation(summary = "Enroll in a free course", description = "Create or return an active enrollment without payment")
    @PostMapping("/{courseId}/enrollment")
    public ResponseEntity<APIResponse<StudentCourseEnrollmentResponseDTO>> enroll(@PathVariable("courseId") @Positive Long courseId) {
        StudentCourseEnrollmentResponseDTO result = service.enrollFree(courseId);
        HttpStatus status = result.isCreated() ? HttpStatus.CREATED : HttpStatus.OK;
        APIResponse<StudentCourseEnrollmentResponseDTO> response = APIResponse.<StudentCourseEnrollmentResponseDTO>builder()
            .code(1000)
            .status(status.value())
            .message(result.isCreated() ? "Đăng ký khóa học miễn phí thành công" : "Bạn đã có quyền học khóa học này")
            .data(result)
            .build();
        if (result.isCreated()) {
            return ResponseEntity.created(URI.create("/api/student/courses/" + courseId + "/enrollment"))
                .cacheControl(CacheControl.noStore())
                .body(response);
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }
}
