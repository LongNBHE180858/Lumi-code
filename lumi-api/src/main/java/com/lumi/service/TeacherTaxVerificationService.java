package com.lumi.service;

import com.lumi.domain.TeacherVerification;
import com.lumi.service.dto.TeacherTaxVerificationDTOs.*;
import com.lumi.service.dto.auth.otp.OtpResponseDTO;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Service Interface for Instructor Tax & Bank Verification (CCCD/MST 12 digits + Bank Account + Consent + 2FA)
 * and Admin review decisions under Decrees 13/2023, 117/2025, 68/2026 & Circular 86/2024/TT-BTC.
 */
public interface TeacherTaxVerificationService {
    String DEFAULT_POLICY_VERSION = "PDPD-2026.1";
    String TAX_PORTAL_LOOKUP_URL = "https://tracuunnt.gdt.gov.vn/tcnnt/mstcn.jsp";

    String STATUS_UNVERIFIED = "UNVERIFIED";
    String STATUS_PENDING = "PENDING";
    String STATUS_APPROVED = "APPROVED";
    String STATUS_REJECTED = "REJECTED";

    MyTaxVerificationView getMyTaxVerification();

    RevealedTaxVerificationView revealMyTaxVerification();

    BankLookupResponse lookupBankAccount(BankLookupRequest request);

    OtpResponseDTO sendEditOtp(String ipAddress);

    MyTaxVerificationView upsertMyTaxVerification(UpsertTaxVerificationRequest request, String ipAddress);

    Optional<TeacherVerification> findLatestForUser(Long userId);

    String resolveTaxVerificationStatus(Long userId);

    boolean isTaxProfileApproved(Long userId);

    Page<AdminTaxVerificationView> listForAdmin(String status, Pageable pageable);

    AdminTaxVerificationView getForAdmin(Long id);

    RevealedTaxVerificationView revealForAdmin(Long id, String ipAddress, String userAgent);

    AdminTaxVerificationView approveForAdmin(Long id, String ipAddress, String userAgent);

    AdminTaxVerificationView rejectForAdmin(Long id, String reason, String ipAddress, String userAgent);
}
