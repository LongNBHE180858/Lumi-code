package com.lumi.web.rest;

import com.lumi.service.ParentStudentRegistrationService;
import com.lumi.service.dto.APIResponse;
import com.lumi.service.dto.auth.PrimaryStudentRegisterRequestDTO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class ParentStudentRegistrationResource {

    private final ParentStudentRegistrationService registration;

    public ParentStudentRegistrationResource(ParentStudentRegistrationService registration) {
        this.registration = registration;
    }

    @PostMapping("/parent/student-link-code")
    @PreAuthorize("hasAuthority('ROLE_PARENT')")
    public ResponseEntity<APIResponse<ParentStudentRegistrationService.LinkCode>> createLinkCode() {
        var code = registration.createParentCode();
        return ResponseEntity.ok(
            APIResponse.<ParentStudentRegistrationService.LinkCode>builder()
                .status(HttpStatus.OK.value())
                .code(1000)
                .message("Mã liên kết đã được tạo.")
                .data(code)
                .build()
        );
    }

    public record ExistingLinkRequest(@NotBlank @jakarta.validation.constraints.Size(max = 36) String code) {}

    @PostMapping("/student/parent-links")
    @PreAuthorize("hasAuthority('ROLE_STUDENT')")
    public ResponseEntity<Void> linkExistingStudent(@Valid @RequestBody ExistingLinkRequest request) {
        registration.linkExistingStudent(request.code());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/auth/student/primary/register")
    public ResponseEntity<APIResponse<ParentStudentRegistrationService.RegisteredStudent>> registerPrimaryStudent(
        @Valid @RequestBody PrimaryStudentRegisterRequestDTO request
    ) {
        var student = registration.registerPrimaryStudent(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(
            APIResponse.<ParentStudentRegistrationService.RegisteredStudent>builder()
                .status(HttpStatus.CREATED.value())
                .code(1000)
                .message("Tài khoản học sinh đã được tạo và liên kết với phụ huynh. Có thể đăng nhập ngay.")
                .data(student)
                .build()
        );
    }
}
