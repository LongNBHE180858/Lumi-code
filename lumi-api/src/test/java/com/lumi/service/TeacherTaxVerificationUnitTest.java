package com.lumi.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.lumi.domain.AuditLog;
import com.lumi.domain.Authority;
import com.lumi.domain.TeacherVerification;
import com.lumi.domain.User;
import com.lumi.domain.enumeration.OtpPurpose;
import com.lumi.repository.AuditLogRepository;
import com.lumi.repository.TeacherVerificationRepository;
import com.lumi.repository.UserProfileRepository;
import com.lumi.repository.UserRepository;
import com.lumi.security.AuthoritiesConstants;
import com.lumi.security.SensitiveDataCipher;
import com.lumi.service.dto.TeacherTaxVerificationDTOs.UpsertTaxVerificationRequest;
import com.lumi.service.dto.auth.otp.VerifyOtpRequestDTO;
import com.lumi.service.impl.BankAccountLookupServiceImpl;
import com.lumi.service.impl.TeacherTaxVerificationServiceImpl;
import com.lumi.web.rest.errors.BadRequestAlertException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class TeacherTaxVerificationUnitTest {

    private static final String TEST_SECRET = "0123456789abcdef0123456789abcdef0123456789abcdef";

    @Mock
    private TeacherVerificationRepository verificationRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private UserProfileRepository userProfileRepository;

    @Mock
    private OtpService otpService;

    @Mock
    private NotificationService notificationService;

    @Mock
    private AuditLogRepository auditLogRepository;

    @Mock
    private EntityManager entityManager;

    private SensitiveDataCipher cipher;
    private BankAccountLookupService bankLookupService;
    private TeacherTaxVerificationService service;
    private User instructor;
    private User admin;

    @BeforeEach
    void setUp() {
        cipher = new SensitiveDataCipher(TEST_SECRET);
        bankLookupService = new BankAccountLookupServiceImpl(false, "https://api.vietqr.io/v2/lookup", "", "", new ObjectMapper());
        service = new TeacherTaxVerificationServiceImpl(
            verificationRepository,
            userRepository,
            userProfileRepository,
            cipher,
            bankLookupService,
            otpService,
            notificationService,
            auditLogRepository,
            entityManager
        );

        Authority instructorAuth = new Authority();
        instructorAuth.setName(AuthoritiesConstants.INSTRUCTOR);
        instructor = new User();
        instructor.setId(10L);
        instructor.setLogin("binhnt09_instructor");
        instructor.setFirstName("BinhNT09");
        instructor.setLastName("Ngô");
        instructor.setEmail("nam@example.com");
        instructor.setActivated(true);
        instructor.setAuthorities(Set.of(instructorAuth));

        Authority adminAuth = new Authority();
        adminAuth.setName(AuthoritiesConstants.ADMIN);
        admin = new User();
        admin.setId(1L);
        admin.setLogin("admin");
        admin.setFirstName("Quản");
        admin.setLastName("Trị");
        admin.setEmail("admin@example.com");
        admin.setActivated(true);
        admin.setAuthorities(Set.of(adminAuth));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void authenticateAs(String login, String authority) {
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(login, "token", List.of(new SimpleGrantedAuthority(authority)))
        );
    }

    @Test
    void cipherEncryptsWithDistinctIvHashesDeterministicallyAndMasks() {
        String cccd = "001095012345";
        String enc1 = cipher.encrypt(cccd);
        String enc2 = cipher.encrypt(cccd);

        assertThat(enc1).isNotEqualTo(cccd).isNotEqualTo(enc2);
        assertThat(cipher.decrypt(enc1)).isEqualTo(cccd);
        assertThat(cipher.decrypt(enc2)).isEqualTo(cccd);
        assertThat(cipher.decryptAndMask(enc1)).isEqualTo("********2345");
        assertThat(cipher.mask("19036123456789")).isEqualTo("**********6789");
        assertThat(cipher.hashNationalId(cccd)).isEqualTo(cipher.hashNationalId(cccd)).hasSize(64);
    }

    @Test
    @SuppressWarnings("unchecked")
    void initialSubmissionAllowsCustomHolderNameDifferentFromDisplayAccountName() {
        authenticateAs("binhnt09_instructor", AuthoritiesConstants.INSTRUCTOR);
        when(userRepository.findOneWithAuthoritiesByLogin("binhnt09_instructor")).thenReturn(Optional.of(instructor));
        when(verificationRepository.existsByNationalIdHashAndUserIdNot(any(), eq(10L))).thenReturn(false);
        when(verificationRepository.findFirstByUserIdAndNationalIdHashIsNotNullOrderByIdDesc(10L)).thenReturn(Optional.empty());
        TypedQuery<User> mockQuery = mock(TypedQuery.class);
        when(entityManager.createQuery(anyString(), eq(User.class))).thenReturn(mockQuery);
        when(mockQuery.setParameter(anyString(), any())).thenReturn(mockQuery);
        when(mockQuery.getResultList()).thenReturn(List.of(admin));
        when(verificationRepository.saveAndFlush(any(TeacherVerification.class))).thenAnswer(inv -> {
            TeacherVerification tv = inv.getArgument(0);
            tv.setId(99L);
            return tv;
        });

        var req = new UpsertTaxVerificationRequest(
            "001095012345",
            "001095012345",
            "MB",
            "MBBank - Ngân hàng TMCP Quân đội",
            "1029384756",
            "Ngô Thanh Bình",
            true,
            "PDPD-2026.1",
            null
        );

        var view = service.upsertMyTaxVerification(req, "203.113.10.5");

        assertThat(view.status()).isEqualTo("PENDING");
        assertThat(view.registeredFullName()).isEqualTo("BinhNT09 Ngô");
        assertThat(view.maskedNationalId()).isEqualTo("********2345");
        assertThat(view.maskedTaxId()).isEqualTo("********2345");
        assertThat(view.maskedBankAccount()).isEqualTo("******4756");
        assertThat(view.accountHolderName()).isEqualTo("NGO THANH BINH");
        assertThat(view.bankLookupEnabled()).isFalse();
        assertThat(view.consentPolicyVersion()).isEqualTo("PDPD-2026.1");
        assertThat(view.consentAcceptedAt()).isNotNull();

        ArgumentCaptor<TeacherVerification> captor = ArgumentCaptor.forClass(TeacherVerification.class);
        verify(verificationRepository).saveAndFlush(captor.capture());
        TeacherVerification saved = captor.getValue();
        assertThat(saved.getNationalIdEncrypted()).doesNotContain("001095012345");
        assertThat(saved.getBankAccountEncrypted()).doesNotContain("1029384756");
        assertThat(saved.getConsentIpAddress()).isEqualTo("203.113.10.5");
        verify(otpService, never()).verifyOtp(any());
    }

    @Test
    void rejectsMissingConsentInvalidHolderNameAndDuplicateNationalId() {
        authenticateAs("binhnt09_instructor", AuthoritiesConstants.INSTRUCTOR);
        when(userRepository.findOneWithAuthoritiesByLogin("binhnt09_instructor")).thenReturn(Optional.of(instructor));

        // 1. Missing consent
        var noConsent = new UpsertTaxVerificationRequest(
            "001095012345",
            "001095012345",
            "VCB",
            "Vietcombank",
            "1029384756",
            "NGO THANH BINH",
            false,
            "PDPD-2026.1",
            null
        );
        assertThatThrownBy(() -> service.upsertMyTaxVerification(noConsent, "127.0.0.1"))
            .isInstanceOf(BadRequestAlertException.class)
            .hasMessageContaining("Nghị định 13/2023/NĐ-CP");

        // 2. Invalid bank account holder name (single char / symbols)
        when(verificationRepository.existsByNationalIdHashAndUserIdNot(any(), eq(10L))).thenReturn(false);
        var invalidHolder = new UpsertTaxVerificationRequest(
            "001095012345",
            "001095012345",
            "VCB",
            "Vietcombank",
            "1029384756",
            "***",
            true,
            "PDPD-2026.1",
            null
        );
        assertThatThrownBy(() -> service.upsertMyTaxVerification(invalidHolder, "127.0.0.1"))
            .isInstanceOf(BadRequestAlertException.class)
            .hasMessageContaining("Tên chủ tài khoản ngân hàng");

        // 3. Duplicate National ID
        when(verificationRepository.existsByNationalIdHashAndUserIdNot(any(), eq(10L))).thenReturn(true);
        var dupReq = new UpsertTaxVerificationRequest(
            "001095012345",
            "001095012345",
            "VCB",
            "Vietcombank",
            "1029384756",
            "NGO THANH BINH",
            true,
            "PDPD-2026.1",
            null
        );
        assertThatThrownBy(() -> service.upsertMyTaxVerification(dupReq, "127.0.0.1"))
            .isInstanceOf(BadRequestAlertException.class)
            .hasMessageContaining("đã được liên kết");
    }

    @Test
    void editingExistingProfileRequires2faOtpAndResetsApprovedToPending() {
        authenticateAs("binhnt09_instructor", AuthoritiesConstants.INSTRUCTOR);
        when(userRepository.findOneWithAuthoritiesByLogin("binhnt09_instructor")).thenReturn(Optional.of(instructor));
        when(verificationRepository.existsByNationalIdHashAndUserIdNot(any(), eq(10L))).thenReturn(false);

        TeacherVerification existing = new TeacherVerification();
        existing.setId(55L);
        existing.setUser(instructor);
        existing.setVerificationStatus("APPROVED");
        existing.setApprovedAt(Instant.now());
        existing.setNationalIdEncrypted(cipher.encrypt("001095012345"));
        existing.setNationalIdHash(cipher.hashNationalId("001095012345"));
        when(verificationRepository.findFirstByUserIdAndNationalIdHashIsNotNullOrderByIdDesc(10L)).thenReturn(Optional.of(existing));

        var withoutOtp = new UpsertTaxVerificationRequest(
            "001095012345",
            "001095012345",
            "MB",
            "MBBank",
            "9998887776",
            "NGO THANH BINH",
            true,
            "PDPD-2026.1",
            null
        );
        assertThatThrownBy(() -> service.upsertMyTaxVerification(withoutOtp, "127.0.0.1"))
            .isInstanceOf(BadRequestAlertException.class)
            .hasMessageContaining("2FA");

        when(verificationRepository.saveAndFlush(any(TeacherVerification.class))).thenAnswer(inv -> inv.getArgument(0));
        var withOtp = new UpsertTaxVerificationRequest(
            "001095012345",
            "001095012345",
            "MB",
            "MBBank",
            "9998887776",
            "NGO THANH BINH",
            true,
            "PDPD-2026.1",
            "654321"
        );

        var updated = service.upsertMyTaxVerification(withOtp, "127.0.0.1");
        verify(otpService).verifyOtp(
            argThat(
                (VerifyOtpRequestDTO r) ->
                    "nam@example.com".equals(r.getEmail()) &&
                    r.getPurpose() == OtpPurpose.TAX_BANK_UPDATE &&
                    "654321".equals(r.getOtpCode())
            )
        );
        assertThat(updated.status()).isEqualTo("PENDING");
        assertThat(updated.approvedAt()).isNull();
    }

    @Test
    void revealEndpointsDecryptForOwnerAndAdminWithAuditLoggingWhileBlockingReviewer() {
        TeacherVerification saved = new TeacherVerification();
        saved.setId(77L);
        saved.setUser(instructor);
        saved.setNationalIdEncrypted(cipher.encrypt("001095001024"));
        saved.setNationalIdHash(cipher.hashNationalId("001095001024"));
        saved.setTaxIdEncrypted(cipher.encrypt("001095001024"));
        saved.setBankCode("MB");
        saved.setBankName("MBBank");
        saved.setBankAccountEncrypted(cipher.encrypt("0323453494"));
        saved.setAccountHolderName("NGO THANH BINH");

        // 1. Instructor reveals own record
        authenticateAs("binhnt09_instructor", AuthoritiesConstants.INSTRUCTOR);
        when(userRepository.findOneWithAuthoritiesByLogin("binhnt09_instructor")).thenReturn(Optional.of(instructor));
        when(verificationRepository.findFirstByUserIdAndNationalIdHashIsNotNullOrderByIdDesc(10L)).thenReturn(Optional.of(saved));

        var ownRevealed = service.revealMyTaxVerification();
        assertThat(ownRevealed.nationalId()).isEqualTo("001095001024");
        assertThat(ownRevealed.taxId()).isEqualTo("001095001024");
        assertThat(ownRevealed.bankAccount()).isEqualTo("0323453494");
        assertThat(ownRevealed.vietQrImageUrl()).contains("img.vietqr.io/image/MB-0323453494-compact2.png");

        // 2. Content Reviewer is denied admin reveal
        Authority reviewerAuth = new Authority();
        reviewerAuth.setName(AuthoritiesConstants.REVIEWER);
        User reviewer = new User();
        reviewer.setId(2L);
        reviewer.setLogin("reviewer");
        reviewer.setActivated(true);
        reviewer.setAuthorities(Set.of(reviewerAuth));
        authenticateAs("reviewer", AuthoritiesConstants.REVIEWER);
        when(userRepository.findOneWithAuthoritiesByLogin("reviewer")).thenReturn(Optional.of(reviewer));

        assertThatThrownBy(() -> service.revealForAdmin(77L, "10.0.0.1", "JUnit")).isInstanceOf(AccessDeniedException.class);

        // 3. Admin reveals record and AuditLog is recorded without raw PII in log details
        authenticateAs("admin", AuthoritiesConstants.ADMIN);
        when(userRepository.findOneWithAuthoritiesByLogin("admin")).thenReturn(Optional.of(admin));
        when(verificationRepository.findOneWithToOneRelationships(77L)).thenReturn(Optional.of(saved));

        var adminRevealed = service.revealForAdmin(77L, "10.0.0.2", "Mozilla/5.0");
        assertThat(adminRevealed.nationalId()).isEqualTo("001095001024");
        assertThat(adminRevealed.bankAccount()).isEqualTo("0323453494");
        assertThat(adminRevealed.taxPortalLookupUrl()).isEqualTo("https://tracuunnt.gdt.gov.vn/tcnnt/mstcn.jsp");

        ArgumentCaptor<AuditLog> auditCaptor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).save(auditCaptor.capture());
        AuditLog audit = auditCaptor.getValue();
        assertThat(audit.getAction()).isEqualTo("REVEAL_TEACHER_TAX_PII");
        assertThat(audit.getDetails()).doesNotContain("001095001024").doesNotContain("0323453494");
    }
}
