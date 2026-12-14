package com.lumi.web.rest;

import com.lumi.service.TeacherTaxVerificationService;
import com.lumi.service.dto.APIResponse;
import com.lumi.service.dto.TeacherTaxVerificationDTOs.*;
import com.lumi.service.dto.auth.otp.OtpResponseDTO;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/profile/tax-verification")
@RequiredArgsConstructor
public class TeacherTaxVerificationResource {

    private final TeacherTaxVerificationService service;

    @Operation(summary = "Get current instructor's masked tax & bank verification profile")
    @GetMapping
    public ResponseEntity<APIResponse<MyTaxVerificationView>> getMyTaxVerification() {
        APIResponse<MyTaxVerificationView> response = APIResponse.<MyTaxVerificationView>builder()
            .code(1000)
            .status(HttpStatus.OK.value())
            .message("Lấy thông tin hồ sơ thuế & ngân hàng thành công")
            .data(service.getMyTaxVerification())
            .build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }

    @Operation(summary = "Reveal current instructor's own unmasked CCCD, personal tax ID, and bank account")
    @PostMapping("/reveal")
    public ResponseEntity<APIResponse<RevealedTaxVerificationView>> revealMyTaxVerification() {
        APIResponse<RevealedTaxVerificationView> response = APIResponse.<RevealedTaxVerificationView>builder()
            .code(1000)
            .status(HttpStatus.OK.value())
            .message("Giải mã thông tin hồ sơ của bạn thành công")
            .data(service.revealMyTaxVerification())
            .build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }

    @Operation(summary = "Lookup bank account holder name for verification")
    @PostMapping("/lookup-bank")
    public ResponseEntity<APIResponse<BankLookupResponse>> lookupBankAccount(@Valid @RequestBody BankLookupRequest request) {
        APIResponse<BankLookupResponse> response = APIResponse.<BankLookupResponse>builder()
            .code(1000)
            .status(HttpStatus.OK.value())
            .message("Tra cứu thông tin tài khoản thành công")
            .data(service.lookupBankAccount(request))
            .build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }

    @Operation(summary = "Send 2FA OTP to instructor email before updating existing tax & bank profile")
    @PostMapping("/otp")
    public ResponseEntity<APIResponse<OtpResponseDTO>> sendEditOtp(HttpServletRequest httpRequest) {
        OtpResponseDTO otp = service.sendEditOtp(extractClientIp(httpRequest));
        APIResponse<OtpResponseDTO> response = APIResponse.<OtpResponseDTO>builder()
            .code(1000)
            .status(HttpStatus.OK.value())
            .message(otp.getMessage())
            .data(otp)
            .build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }

    @Operation(summary = "Submit or update instructor tax & bank verification profile")
    @PutMapping
    public ResponseEntity<APIResponse<MyTaxVerificationView>> upsertMyTaxVerification(
        @Valid @RequestBody UpsertTaxVerificationRequest request,
        HttpServletRequest httpRequest
    ) {
        MyTaxVerificationView updated = service.upsertMyTaxVerification(request, extractClientIp(httpRequest));
        APIResponse<MyTaxVerificationView> response = APIResponse.<MyTaxVerificationView>builder()
            .code(1000)
            .status(HttpStatus.OK.value())
            .message("Đã gửi hồ sơ thuế & ngân hàng. Vui lòng chờ Quản trị viên phê duyệt.")
            .data(updated)
            .build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }

    private static String extractClientIp(HttpServletRequest request) {
        if (request == null) return null;
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
