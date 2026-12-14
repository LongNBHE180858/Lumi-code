package com.lumi.web.rest;

import com.lumi.service.ClassroomProctorService;
import com.lumi.service.dto.APIResponse;
import com.lumi.service.dto.studyClass.ClassExamDTO;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class ClassroomProctorResource {

    private final ClassroomProctorService service;

    public ClassroomProctorResource(ClassroomProctorService service) {
        this.service = service;
    }

    private <T> ResponseEntity<APIResponse<T>> result(HttpStatus status, T data) {
        return ResponseEntity.status(status).body(
            APIResponse.<T>builder().status(status.value()).code(1000).message("Thành công").data(data).build()
        );
    }

    @Operation(summary = "Ghi nhận sự kiện vi phạm khi làm bài")
    @PostMapping("/student/classes/{classId}/exams/{examId}/attempts/{attemptId}/violations")
    @PreAuthorize("hasAuthority('ROLE_STUDENT')")
    public ResponseEntity<APIResponse<ClassExamDTO.ViolationResponse>> recordViolation(
        @PathVariable Long classId,
        @PathVariable Long examId,
        @PathVariable Long attemptId,
        @Valid @RequestBody ClassExamDTO.RecordViolationRequest input
    ) {
        return result(HttpStatus.OK, service.recordViolation(classId, examId, attemptId, input));
    }

    @Operation(summary = "Gửi tín hiệu hoạt động khi làm bài")
    @PostMapping("/student/classes/{classId}/exams/{examId}/attempts/{attemptId}/heartbeat")
    @PreAuthorize("hasAuthority('ROLE_STUDENT')")
    public ResponseEntity<APIResponse<ClassExamDTO.HeartbeatResponse>> heartbeat(
        @PathVariable Long classId,
        @PathVariable Long examId,
        @PathVariable Long attemptId
    ) {
        return result(HttpStatus.OK, service.heartbeat(classId, examId, attemptId));
    }

    @Operation(summary = "Theo dõi trực tiếp bài kiểm tra của lớp")
    @GetMapping("/instructor/classes/{classId}/exams/{examId}/monitoring")
    @PreAuthorize("hasAuthority('ROLE_INSTRUCTOR')")
    public ResponseEntity<APIResponse<ClassExamDTO.ExamMonitoringView>> liveMonitoring(
        @PathVariable Long classId,
        @PathVariable Long examId
    ) {
        return result(HttpStatus.OK, service.liveMonitoring(classId, examId));
    }

    @Operation(summary = "Buộc nộp bài của học sinh")
    @PostMapping("/instructor/classes/{classId}/exams/{examId}/attempts/{attemptId}/force-submit")
    @PreAuthorize("hasAuthority('ROLE_INSTRUCTOR')")
    public ResponseEntity<APIResponse<ClassExamDTO.LiveStudentAttempt>> forceSubmit(
        @PathVariable Long classId,
        @PathVariable Long examId,
        @PathVariable Long attemptId
    ) {
        return result(HttpStatus.OK, service.forceSubmitAttempt(classId, examId, attemptId));
    }

    @Operation(summary = "Lấy tổng quan giám sát dành cho phụ huynh")
    @GetMapping("/parent/monitoring")
    @PreAuthorize("hasAuthority('ROLE_PARENT')")
    public ResponseEntity<APIResponse<ClassExamDTO.ParentMonitoringView>> parentMonitoring() {
        return result(HttpStatus.OK, service.parentMonitoringOverview());
    }

    public record ConsentRequest(@jakarta.validation.constraints.NotBlank String version) {}

    @PutMapping("/parent/links/{linkId}/monitoring-consent")
    @PreAuthorize("hasAuthority('ROLE_PARENT')")
    public ResponseEntity<APIResponse<ClassExamDTO.MonitoringConsent>> grantMonitoringConsent(
        @PathVariable Long linkId,
        @Valid @RequestBody ConsentRequest input
    ) {
        return result(HttpStatus.OK, service.updateMonitoringConsent(linkId, true, input.version()));
    }

    @DeleteMapping("/parent/links/{linkId}/monitoring-consent")
    @PreAuthorize("hasAuthority('ROLE_PARENT')")
    public ResponseEntity<APIResponse<ClassExamDTO.MonitoringConsent>> revokeMonitoringConsent(@PathVariable Long linkId) {
        return result(HttpStatus.OK, service.updateMonitoringConsent(linkId, false, null));
    }

    @Operation(summary = "Xem xét sự kiện vi phạm")
    @PutMapping("/instructor/classes/{classId}/exams/{examId}/violations/{eventId}/review")
    @PreAuthorize("hasAuthority('ROLE_INSTRUCTOR')")
    public ResponseEntity<APIResponse<ClassExamDTO.ProctorEventView>> reviewViolation(
        @PathVariable Long classId,
        @PathVariable Long examId,
        @PathVariable Long eventId,
        @Valid @RequestBody ClassExamDTO.ReviewViolationRequest input
    ) {
        return result(HttpStatus.OK, service.reviewViolation(classId, examId, eventId, input));
    }

    @Operation(summary = "Lưu nhận xét cho lượt làm bài")
    @PutMapping("/instructor/classes/{classId}/exams/{examId}/attempts/{attemptId}/feedback")
    @PreAuthorize("hasAuthority('ROLE_INSTRUCTOR')")
    public ResponseEntity<Void> saveFeedback(
        @PathVariable Long classId,
        @PathVariable Long examId,
        @PathVariable Long attemptId,
        @Valid @RequestBody ClassExamDTO.AttemptFeedbackRequest input
    ) {
        service.saveAttemptFeedback(classId, examId, attemptId, input);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Lưu nhận xét tiến độ của học sinh")
    @PutMapping("/instructor/classes/{classId}/students/{studentId}/remark")
    @PreAuthorize("hasAuthority('ROLE_INSTRUCTOR')")
    public ResponseEntity<APIResponse<ClassExamDTO.StudentRemarkResponse>> saveStudentRemark(
        @PathVariable Long classId,
        @PathVariable Long studentId,
        @Valid @RequestBody ClassExamDTO.StudentRemarkRequest input
    ) {
        return result(HttpStatus.OK, service.saveStudentRemark(classId, studentId, input));
    }
}
