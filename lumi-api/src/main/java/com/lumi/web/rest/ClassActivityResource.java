package com.lumi.web.rest;

import com.lumi.service.ClassActivityService;
import com.lumi.service.ClassActivityService.*;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class ClassActivityResource {

    private final ClassActivityService service;

    public ClassActivityResource(ClassActivityService service) {
        this.service = service;
    }

    @Operation(summary = "Lấy tiến độ học bài của học sinh trong lớp")
    @GetMapping("/student/classes/{classId}/lesson-activity")
    @PreAuthorize("hasAuthority('ROLE_STUDENT')")
    public List<LessonState> studentProgress(@PathVariable Long classId) {
        return service.studentLessonStates(classId);
    }

    @Operation(summary = "Lưu tiến độ xem tài liệu của học sinh")
    @PutMapping("/student/classes/{classId}/lesson-activity/{materialId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('ROLE_STUDENT')")
    public void saveMedia(@PathVariable Long classId, @PathVariable Long materialId, @Valid @RequestBody SaveMedia request) {
        service.saveMedia(classId, materialId, request);
    }

    @Operation(summary = "Lấy số liệu học bài của lớp dành cho giáo viên")
    @GetMapping("/instructor/classes/{classId}/lesson-activity")
    @PreAuthorize("hasAuthority('ROLE_INSTRUCTOR')")
    public List<LessonCount> instructorProgress(@PathVariable Long classId) {
        return service.instructorLessonCounts(classId);
    }

    @Operation(summary = "Lấy thông báo của lớp")
    @GetMapping("/classes/{classId}/announcements")
    @PreAuthorize("hasAnyAuthority('ROLE_INSTRUCTOR','ROLE_STUDENT')")
    public List<Announcement> announcements(@PathVariable Long classId) {
        return service.readAnnouncements(classId);
    }

    @Operation(summary = "Đăng thông báo cho lớp")
    @PostMapping("/instructor/classes/{classId}/announcements")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('ROLE_INSTRUCTOR')")
    public void publish(@PathVariable Long classId, @Valid @RequestBody CreateAnnouncement request) {
        service.publishAnnouncement(classId, request);
    }

    @Operation(summary = "Lấy danh sách lớp của học sinh được liên kết với phụ huynh")
    @GetMapping("/parent/students/{studentId}/classes")
    @PreAuthorize("hasAuthority('ROLE_PARENT')")
    public List<ChildClass> childClasses(@PathVariable Long studentId) {
        return service.childClasses(studentId);
    }

    @Operation(summary = "Lấy chi tiết lớp của học sinh được liên kết với phụ huynh")
    @GetMapping("/parent/students/{studentId}/classes/{classId}")
    @PreAuthorize("hasAuthority('ROLE_PARENT')")
    public ChildClassView childClass(@PathVariable Long studentId, @PathVariable Long classId) {
        return service.childClass(studentId, classId);
    }
}
