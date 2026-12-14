package com.lumi.web.rest;

import com.lumi.service.ClassroomMaterialService;
import com.lumi.service.ClassroomService;
import com.lumi.service.dto.APIResponse;
import com.lumi.service.dto.studyClass.ClassroomDTO;
import com.lumi.service.storage.ClassroomObjectStorage;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
public class ClassroomResource {

    private final ClassroomService service;
    private final ClassroomMaterialService materialService;
    private final java.util.Optional<com.lumi.service.ai.LessonSummaryService> lessonSummaryService;

    public ClassroomResource(
        ClassroomService service,
        ClassroomMaterialService materialService,
        java.util.Optional<com.lumi.service.ai.LessonSummaryService> lessonSummaryService
    ) {
        this.service = service;
        this.materialService = materialService;
        this.lessonSummaryService = lessonSummaryService;
    }

    private <T> ResponseEntity<APIResponse<T>> result(HttpStatus status, String message, T data) {
        return ResponseEntity.status(status).body(
            APIResponse.<T>builder().status(status.value()).code(1000).message(message).data(data).build()
        );
    }

    @Operation(summary = "Lấy không gian làm việc của lớp dành cho giáo viên")
    @GetMapping("/instructor/classes/{id}/workspace")
    @PreAuthorize("hasAuthority('ROLE_INSTRUCTOR')")
    public ResponseEntity<APIResponse<ClassroomDTO>> instructorClass(@PathVariable Long id) {
        return result(HttpStatus.OK, "Lấy thông tin lớp thành công", service.instructorClass(id));
    }

    @Operation(summary = "Lấy danh sách thành viên của lớp")
    @GetMapping("/instructor/classes/{id}/members")
    @PreAuthorize("hasAuthority('ROLE_INSTRUCTOR')")
    public ResponseEntity<APIResponse<ClassroomDTO.MemberPage>> instructorMembers(
        @PathVariable Long id,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "10") int size
    ) {
        return result(HttpStatus.OK, "Lấy danh sách học sinh thành công", service.instructorMembers(id, page, size));
    }

    @Operation(summary = "Tải tài liệu hoặc bài học lên lớp")
    @PostMapping(value = "/instructor/classes/{id}/materials", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('ROLE_INSTRUCTOR')")
    public ResponseEntity<APIResponse<ClassroomDTO.Material>> uploadMaterial(
        @PathVariable Long id,
        @RequestParam String title,
        @RequestParam(required = false) String description,
        @RequestPart(value = "file", required = false) MultipartFile file,
        @RequestPart(value = "pdfFile", required = false) MultipartFile pdfFile,
        @RequestPart(value = "videoFile", required = false) MultipartFile videoFile
    ) {
        if (file != null && !file.isEmpty() && pdfFile == null && videoFile == null) {
            String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(java.util.Locale.ROOT);
            if (name.endsWith(".pdf")) pdfFile = file;
            else videoFile = file;
        }
        return result(HttpStatus.CREATED, "Đã tải bài học lên", materialService.upload(id, title, description, pdfFile, videoFile));
    }

    @Operation(summary = "Cập nhật tài liệu hoặc bài học của lớp")
    @PutMapping(value = "/instructor/classes/{id}/materials/{materialId}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('ROLE_INSTRUCTOR')")
    public ResponseEntity<APIResponse<ClassroomDTO.Material>> updateMaterial(
        @PathVariable Long id,
        @PathVariable Long materialId,
        @RequestParam String title,
        @RequestParam(required = false) String description,
        @RequestParam(defaultValue = "false") boolean removePdf,
        @RequestParam(defaultValue = "false") boolean removeVideo,
        @RequestPart(value = "pdfFile", required = false) MultipartFile pdfFile,
        @RequestPart(value = "videoFile", required = false) MultipartFile videoFile
    ) {
        return result(
            HttpStatus.OK,
            "Đã cập nhật bài học",
            materialService.update(id, materialId, title, description, pdfFile, videoFile, removePdf, removeVideo)
        );
    }

    @Operation(summary = "Xóa tài liệu hoặc bài học của lớp")
    @DeleteMapping("/instructor/classes/{id}/materials/{materialId}")
    @PreAuthorize("hasAuthority('ROLE_INSTRUCTOR')")
    public ResponseEntity<Void> deleteMaterial(@PathVariable Long id, @PathVariable Long materialId) {
        materialService.delete(id, materialId);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Sắp xếp thứ tự tài liệu trong lớp")
    @PutMapping("/instructor/classes/{id}/materials/order")
    @PreAuthorize("hasAuthority('ROLE_INSTRUCTOR')")
    public ResponseEntity<APIResponse<List<ClassroomDTO.Material>>> reorderMaterials(
        @PathVariable Long id,
        @RequestBody List<Long> materialIds
    ) {
        return result(HttpStatus.OK, "Đã sắp xếp bài học", materialService.reorder(id, materialIds));
    }

    @Operation(summary = "Tải tệp tài liệu của lớp")
    @GetMapping("/classes/{id}/materials/{materialId}/file")
    @PreAuthorize("hasAnyAuthority('ROLE_INSTRUCTOR', 'ROLE_STUDENT')")
    public ResponseEntity<Resource> materialFile(
        @PathVariable Long id,
        @PathVariable Long materialId,
        @RequestParam(required = false) String media
    ) {
        var access = materialService.accessUrl(id, materialId, media);
        if (access.url().startsWith("https://")) {
            return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(access.url())).build();
        }
        var file = materialService.access(id, materialId, media);
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(file.mimeType()))
            .header("Content-Disposition", "inline") // giúp hiển thị nội dung trong tab
            .header("Cache-Control", "private, no-store") // hỗ trợ không lưu vào cache
            .body(file.resource());
    }

    @Operation(summary = "Lấy thông tin truy cập tài liệu của lớp")
    @GetMapping("/classes/{id}/materials/{materialId}/access")
    @PreAuthorize("hasAnyAuthority('ROLE_INSTRUCTOR', 'ROLE_STUDENT')")
    public ResponseEntity<APIResponse<ClassroomObjectStorage.Access>> materialAccess(
        @PathVariable Long id,
        @PathVariable Long materialId,
        @RequestParam(required = false) String media
    ) {
        return result(HttpStatus.OK, "Đã cấp URL xem bài học", materialService.accessUrl(id, materialId, media));
    }

    @Operation(summary = "Tóm tắt tài liệu của lớp")
    @PostMapping("/classes/{id}/materials/{materialId}/summarize")
    @PreAuthorize("hasAnyAuthority('ROLE_INSTRUCTOR', 'ROLE_STUDENT')")
    public ResponseEntity<APIResponse<java.util.Map<String, String>>> summarizeMaterial(
        @PathVariable Long id,
        @PathVariable Long materialId
    ) {
        var aiService = lessonSummaryService.orElseThrow(() ->
            new org.springframework.web.server.ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Dịch vụ tóm tắt AI hiện chưa được bật"
            )
        );
        String summary = materialService.summarizePdf(id, materialId, aiService);
        return result(HttpStatus.OK, "Đã tạo bản tóm tắt AI", java.util.Map.of("summary", summary));
    }

    @Operation(summary = "Duyệt học sinh tham gia lớp")
    @PostMapping("/instructor/classes/{id}/members/{memberId}/approve")
    @PreAuthorize("hasAuthority('ROLE_INSTRUCTOR')")
    public ResponseEntity<APIResponse<ClassroomDTO.Member>> approveMember(@PathVariable Long id, @PathVariable Long memberId) {
        return result(HttpStatus.OK, "Đã duyệt học sinh", service.approveMember(id, memberId));
    }

    @Operation(summary = "Từ chối yêu cầu tham gia lớp")
    @PostMapping("/instructor/classes/{id}/members/{memberId}/reject")
    @PreAuthorize("hasAuthority('ROLE_INSTRUCTOR')")
    public ResponseEntity<Void> rejectMember(@PathVariable Long id, @PathVariable Long memberId) {
        service.removeMember(id, memberId, true);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Xóa học sinh khỏi lớp")
    @DeleteMapping("/instructor/classes/{id}/members/{memberId}")
    @PreAuthorize("hasAuthority('ROLE_INSTRUCTOR')")
    public ResponseEntity<Void> removeMember(@PathVariable Long id, @PathVariable Long memberId) {
        service.removeMember(id, memberId, false);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Tạo bài tập cho lớp")
    @PostMapping("/instructor/classes/{id}/assignments")
    @PreAuthorize("hasAuthority('ROLE_INSTRUCTOR')")
    public ResponseEntity<APIResponse<ClassroomDTO.Task>> createTask(
        @PathVariable Long id,
        @Valid @RequestBody ClassroomDTO.CreateTaskRequest request
    ) {
        return result(HttpStatus.CREATED, "Đã giao bài tập", service.createTask(id, request));
    }

    @Operation(summary = "Tạo bài tập có tệp đính kèm")
    @PostMapping(value = "/instructor/classes/{id}/assignments/with-file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('ROLE_INSTRUCTOR')")
    public ResponseEntity<APIResponse<ClassroomDTO.Task>> createTaskWithFile(
        @PathVariable Long id,
        @RequestParam String title,
        @RequestParam(required = false) String instructions,
        @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(
            iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE_TIME
        ) java.time.Instant dueAt,
        @RequestPart("file") MultipartFile file
    ) {
        return result(
            HttpStatus.CREATED,
            "Đã giao bài tập",
            service.createTask(id, new ClassroomDTO.CreateTaskRequest(title, instructions, dueAt), file)
        );
    }

    @Operation(summary = "Lấy danh sách lớp của học sinh")
    @GetMapping("/student/classes")
    @PreAuthorize("hasAuthority('ROLE_STUDENT')")
    public ResponseEntity<APIResponse<ClassroomDTO.JoinedClassPage>> studentClasses(
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "10") int size
    ) {
        return result(HttpStatus.OK, "Lấy danh sách lớp thành công", service.studentClasses(page, size));
    }

    @Operation(summary = "Tham gia lớp bằng mã")
    @PostMapping("/student/classes/join")
    @PreAuthorize("hasAuthority('ROLE_STUDENT')")
    public ResponseEntity<APIResponse<ClassroomDTO.JoinedClass>> joinClass(@Valid @RequestBody ClassroomDTO.JoinRequest request) {
        return result(HttpStatus.OK, "Đã xử lý yêu cầu tham gia lớp", service.joinClass(request.code()));
    }

    public record InviteRequest(@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 50) String username) {}

    @Operation(summary = "Mời học sinh vào lớp")
    @PostMapping("/instructor/classes/{id}/invitations")
    @PreAuthorize("hasAuthority('ROLE_INSTRUCTOR')")
    public ResponseEntity<APIResponse<ClassroomDTO.Member>> invite(@PathVariable Long id, @Valid @RequestBody InviteRequest request) {
        return result(HttpStatus.CREATED, "Đã gửi lời mời", service.invite(id, request.username()));
    }

    @Operation(summary = "Chấp nhận lời mời vào lớp")
    @PostMapping("/student/classes/{id}/accept-invitation")
    @PreAuthorize("hasAuthority('ROLE_STUDENT')")
    public ResponseEntity<Void> acceptInvitation(@PathVariable Long id) {
        service.acceptInvitation(id);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Rời khỏi lớp học")
    @DeleteMapping("/student/classes/{id}/membership")
    @PreAuthorize("hasAuthority('ROLE_STUDENT')")
    public ResponseEntity<Void> leave(@PathVariable Long id) {
        service.leaveClass(id);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Lấy không gian lớp học của học sinh")
    @GetMapping("/student/classes/{id}")
    @PreAuthorize("hasAuthority('ROLE_STUDENT')")
    public ResponseEntity<APIResponse<ClassroomDTO>> studentClass(@PathVariable Long id) {
        return result(HttpStatus.OK, "Lấy nội dung lớp thành công", service.studentClass(id));
    }
}
