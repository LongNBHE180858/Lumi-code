package com.lumi.service.impl;

import com.lumi.domain.AuditLog;
import com.lumi.domain.TeacherVerification;
import com.lumi.domain.User;
import com.lumi.domain.UserProfile;
import com.lumi.domain.enumeration.NotificationCategory;
import com.lumi.domain.enumeration.OtpPurpose;
import com.lumi.repository.AuditLogRepository;
import com.lumi.repository.TeacherVerificationRepository;
import com.lumi.repository.UserProfileRepository;
import com.lumi.repository.UserRepository;
import com.lumi.security.AuthoritiesConstants;
import com.lumi.security.SecurityUtils;
import com.lumi.security.SensitiveDataCipher;
import com.lumi.service.BankAccountLookupService;
import com.lumi.service.NotificationService;
import com.lumi.service.OtpService;
import com.lumi.service.TeacherTaxVerificationService;
import com.lumi.service.dto.TeacherTaxVerificationDTOs.*;
import com.lumi.service.dto.auth.otp.OtpResponseDTO;
import com.lumi.service.dto.auth.otp.SendOtpRequestDTO;
import com.lumi.service.dto.auth.otp.VerifyOtpRequestDTO;
import com.lumi.web.rest.errors.BadRequestAlertException;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Service Implementation for {@link TeacherTaxVerificationService}.
 */
@Service
@Transactional
public class TeacherTaxVerificationServiceImpl implements TeacherTaxVerificationService {

    private static final Logger LOG = LoggerFactory.getLogger(TeacherTaxVerificationServiceImpl.class);
    private static final String ENTITY_NAME = "teacherTaxVerification";

    private static final Set<String> SUPPORTED_ADMIN_STATUSES = Set.of(STATUS_PENDING, STATUS_APPROVED, STATUS_REJECTED);

    private final TeacherVerificationRepository verificationRepository;
    private final UserRepository userRepository;
    private final UserProfileRepository userProfileRepository;
    private final SensitiveDataCipher cipher;
    private final BankAccountLookupService bankLookupService;
    private final OtpService otpService;
    private final NotificationService notificationService;
    private final AuditLogRepository auditLogRepository;
    private final EntityManager entityManager;

    public TeacherTaxVerificationServiceImpl(
        TeacherVerificationRepository verificationRepository,
        UserRepository userRepository,
        UserProfileRepository userProfileRepository,
        SensitiveDataCipher cipher,
        BankAccountLookupService bankLookupService,
        OtpService otpService,
        NotificationService notificationService,
        AuditLogRepository auditLogRepository,
        EntityManager entityManager
    ) {
        this.verificationRepository = verificationRepository;
        this.userRepository = userRepository;
        this.userProfileRepository = userProfileRepository;
        this.cipher = cipher;
        this.bankLookupService = bankLookupService;
        this.otpService = otpService;
        this.notificationService = notificationService;
        this.auditLogRepository = auditLogRepository;
        this.entityManager = entityManager;
    }

    @Override
    @Transactional(readOnly = true)
    public MyTaxVerificationView getMyTaxVerification() {
        User instructor = requireInstructorUser();
        Optional<TeacherVerification> existing = verificationRepository.findFirstByUserIdAndNationalIdHashIsNotNullOrderByIdDesc(
            instructor.getId()
        );
        return toMyView(instructor, existing.orElse(null));
    }

    @Override
    @Transactional(readOnly = true)
    public RevealedTaxVerificationView revealMyTaxVerification() {
        User instructor = requireInstructorUser();
        TeacherVerification entity = verificationRepository
            .findFirstByUserIdAndNationalIdHashIsNotNullOrderByIdDesc(instructor.getId())
            .orElseThrow(() -> new BadRequestAlertException("Chưa có hồ sơ thuế & ngân hàng đã lưu.", ENTITY_NAME, "taxProfileNotFound"));
        return toRevealedView(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public BankLookupResponse lookupBankAccount(BankLookupRequest request) {
        requireInstructorUser();
        var verified = bankLookupService.lookupAccountOwner(request.bankCode(), request.bankAccount());
        return new BankLookupResponse(verified.normalizedHolderName(), verified.verifiedViaProvider());
    }

    @Override
    public OtpResponseDTO sendEditOtp(String ipAddress) {
        User instructor = requireInstructorUser();
        if (instructor.getEmail() == null || instructor.getEmail().isBlank()) {
            throw new BadRequestAlertException(
                "Tài khoản cần có địa chỉ email hợp lệ để nhận mã xác thực 2FA.",
                ENTITY_NAME,
                "emailRequiredFor2fa"
            );
        }
        return otpService.sendOtp(new SendOtpRequestDTO(instructor.getEmail(), OtpPurpose.TAX_BANK_UPDATE), ipAddress);
    }

    @Override
    public MyTaxVerificationView upsertMyTaxVerification(UpsertTaxVerificationRequest request, String ipAddress) {
        User instructor = requireInstructorUser();

        if (!Boolean.TRUE.equals(request.consentAccepted())) {
            throw new BadRequestAlertException(
                "Vui lòng xác nhận đồng ý cung cấp và xử lý dữ liệu theo Nghị định 13/2023/NĐ-CP.",
                ENTITY_NAME,
                "consentRequired"
            );
        }

        String nationalId = request.nationalId().trim();
        if (!nationalId.matches("^\\d{12}$")) {
            throw new BadRequestAlertException("Số CCCD/Mã số thuế phải gồm đúng 12 chữ số.", ENTITY_NAME, "invalidNationalId");
        }

        String taxId = request.taxId() == null || request.taxId().isBlank() ? nationalId : request.taxId().trim();
        if (!taxId.matches("^\\d{12}$") || !taxId.equals(nationalId)) {
            throw new BadRequestAlertException(
                "Theo Thông tư 86/2024/TT-BTC, Mã số thuế cá nhân sử dụng đúng 12 chữ số trùng với Số định danh cá nhân (CCCD).",
                ENTITY_NAME,
                "taxIdMustMatchNationalId"
            );
        }

        String bankCode = request.bankCode().trim().toUpperCase(Locale.ROOT);
        String bankName = request.bankName() == null || request.bankName().isBlank() ? bankCode : request.bankName().trim();
        String bankAccount = request.bankAccount().trim();
        if (!bankAccount.matches("^\\d{6,25}$")) {
            throw new BadRequestAlertException(
                "Số tài khoản ngân hàng chỉ gồm chữ số (6 đến 25 ký tự).",
                ENTITY_NAME,
                "invalidBankAccount"
            );
        }

        String nationalIdHash = cipher.hashNationalId(nationalId);
        if (verificationRepository.existsByNationalIdHashAndUserIdNot(nationalIdHash, instructor.getId())) {
            throw new BadRequestAlertException(
                "Số CCCD/Mã số thuế này đã được liên kết với một tài khoản giảng viên khác trên hệ thống.",
                ENTITY_NAME,
                "duplicateNationalId"
            );
        }

        var verifiedOwner = bankLookupService.verifyAccountOwner(bankCode, bankAccount, request.accountHolderName());

        Optional<TeacherVerification> existingOpt = verificationRepository.findFirstByUserIdAndNationalIdHashIsNotNullOrderByIdDesc(
            instructor.getId()
        );

        // GB-154 & IV.2.4: Editing an already submitted/approved tax & bank profile requires 2FA OTP verification
        if (existingOpt.isPresent()) {
            String otpCode = request.otpCode() == null ? "" : request.otpCode().trim();
            if (!otpCode.matches("^\\d{6}$")) {
                throw new BadRequestAlertException(
                    "Vui lòng nhập mã OTP 6 chữ số đã gửi về email để xác thực thay đổi hồ sơ thuế & ngân hàng (2FA).",
                    ENTITY_NAME,
                    "twoFactorOtpRequired"
                );
            }
            if (instructor.getEmail() == null || instructor.getEmail().isBlank()) {
                throw new BadRequestAlertException("Tài khoản chưa có email để xác thực 2FA.", ENTITY_NAME, "emailRequiredFor2fa");
            }
            otpService.verifyOtp(new VerifyOtpRequestDTO(instructor.getEmail(), OtpPurpose.TAX_BANK_UPDATE, otpCode));
        }

        Instant now = Instant.now();
        TeacherVerification entity = existingOpt.orElseGet(() -> {
            TeacherVerification created = new TeacherVerification();
            created.setUser(instructor);
            return created;
        });

        entity.setNationalIdEncrypted(cipher.encrypt(nationalId));
        entity.setNationalIdHash(nationalIdHash);
        entity.setTaxIdEncrypted(cipher.encrypt(taxId));
        entity.setBankCode(bankCode);
        entity.setBankName(bankName);
        entity.setBankAccountEncrypted(cipher.encrypt(bankAccount));
        entity.setAccountHolderName(verifiedOwner.normalizedHolderName());
        entity.setConsentAcceptedAt(now);
        entity.setConsentIpAddress(truncate(ipAddress, 64));
        entity.setConsentPolicyVersion(
            request.policyVersion() == null || request.policyVersion().isBlank()
                ? DEFAULT_POLICY_VERSION
                : truncate(request.policyVersion().trim(), 50)
        );
        entity.setVerificationStatus(STATUS_PENDING);
        entity.setSubmittedAt(now);
        entity.setApprovedAt(null);
        entity.setReviewedAt(null);
        entity.setReviewedBy(null);
        entity.setRejectionReason(null);

        TeacherVerification saved = verificationRepository.saveAndFlush(entity);
        LOG.info("Teacher tax/bank verification submitted for userId={} status=PENDING", instructor.getId());

        notifyAdminsOnSubmission(instructor, saved.getId());

        return toMyView(instructor, saved);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<TeacherVerification> findLatestForUser(Long userId) {
        if (userId == null) {
            return Optional.empty();
        }
        return verificationRepository.findFirstByUserIdAndNationalIdHashIsNotNullOrderByIdDesc(userId);
    }

    @Override
    @Transactional(readOnly = true)
    public String resolveTaxVerificationStatus(Long userId) {
        return findLatestForUser(userId)
            .map(TeacherVerification::getVerificationStatus)
            .filter(s -> s != null && !s.isBlank())
            .orElse(STATUS_UNVERIFIED);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isTaxProfileApproved(Long userId) {
        return STATUS_APPROVED.equals(resolveTaxVerificationStatus(userId));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<AdminTaxVerificationView> listForAdmin(String status, Pageable pageable) {
        String normalizedStatus =
            status == null || status.isBlank() || "ALL".equalsIgnoreCase(status) ? null : status.trim().toUpperCase(Locale.ROOT);
        if (normalizedStatus != null && !SUPPORTED_ADMIN_STATUSES.contains(normalizedStatus)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Trạng thái lọc không hợp lệ");
        }
        return verificationRepository.findTaxVerificationsByStatus(normalizedStatus, pageable).map(this::toAdminView);
    }

    @Override
    @Transactional(readOnly = true)
    public AdminTaxVerificationView getForAdmin(Long id) {
        TeacherVerification entity = verificationRepository
            .findOneWithToOneRelationships(id)
            .filter(tv -> tv.getNationalIdHash() != null)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy hồ sơ thuế & ngân hàng"));
        return toAdminView(entity);
    }

    @Override
    public RevealedTaxVerificationView revealForAdmin(Long id, String ipAddress, String userAgent) {
        User admin = requireAdminUser();
        TeacherVerification entity = verificationRepository
            .findOneWithToOneRelationships(id)
            .filter(tv -> tv.getNationalIdHash() != null)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy hồ sơ thuế & ngân hàng"));

        recordAudit(
            admin,
            "REVEAL_TEACHER_TAX_PII",
            entity.getId(),
            "Admin viewed unmasked CCCD/MST and bank account for instructor userId=" + entity.getUser().getId(),
            ipAddress,
            userAgent
        );

        return toRevealedView(entity);
    }

    @Override
    public AdminTaxVerificationView approveForAdmin(Long id, String ipAddress, String userAgent) {
        User admin = requireAdminUser();
        TeacherVerification entity = verificationRepository
            .findTaxVerificationForUpdate(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy hồ sơ thuế & ngân hàng"));

        if (!STATUS_PENDING.equals(entity.getVerificationStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Hồ sơ này đã được xử lý trước đó");
        }

        Instant now = Instant.now();
        entity.setVerificationStatus(STATUS_APPROVED);
        entity.setApprovedAt(now);
        entity.setReviewedAt(now);
        entity.setReviewedBy(admin);
        entity.setRejectionReason(null);
        TeacherVerification saved = verificationRepository.saveAndFlush(entity);

        recordAudit(
            admin,
            "APPROVE_TEACHER_TAX_PROFILE",
            saved.getId(),
            "Approved tax & bank verification for instructor userId=" + saved.getUser().getId() + ", bank=" + saved.getBankCode(),
            ipAddress,
            userAgent
        );

        notifyInstructorDecision(
            saved.getUser(),
            "Hồ sơ thuế & ngân hàng đã được phê duyệt",
            "Hồ sơ CCCD/Mã số thuế và tài khoản ngân hàng của bạn đã được phê duyệt. Bạn đã có thể gửi duyệt khóa học có thu phí.",
            "TEACHER_TAX_APPROVED",
            saved.getId()
        );

        return toAdminView(saved);
    }

    @Override
    public AdminTaxVerificationView rejectForAdmin(Long id, String reason, String ipAddress, String userAgent) {
        User admin = requireAdminUser();
        String cleanReason = reason == null ? "" : reason.trim();
        if (cleanReason.isEmpty() || cleanReason.length() > 2000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Lý do từ chối phải từ 1 đến 2000 ký tự");
        }

        TeacherVerification entity = verificationRepository
            .findTaxVerificationForUpdate(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy hồ sơ thuế & ngân hàng"));

        if (!STATUS_PENDING.equals(entity.getVerificationStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Hồ sơ này đã được xử lý trước đó");
        }

        Instant now = Instant.now();
        entity.setVerificationStatus(STATUS_REJECTED);
        entity.setApprovedAt(null);
        entity.setReviewedAt(now);
        entity.setReviewedBy(admin);
        entity.setRejectionReason(cleanReason);
        TeacherVerification saved = verificationRepository.saveAndFlush(entity);

        recordAudit(
            admin,
            "REJECT_TEACHER_TAX_PROFILE",
            saved.getId(),
            "Rejected tax & bank verification for instructor userId=" + saved.getUser().getId(),
            ipAddress,
            userAgent
        );

        notifyInstructorDecision(
            saved.getUser(),
            "Hồ sơ thuế & ngân hàng cần cập nhật lại",
            "Hồ sơ CCCD/Mã số thuế và ngân hàng của bạn chưa được duyệt. Lý do: " + cleanReason,
            "TEACHER_TAX_REJECTED",
            saved.getId()
        );

        return toAdminView(saved);
    }

    private RevealedTaxVerificationView toRevealedView(TeacherVerification entity) {
        String nationalId = cipher.decrypt(entity.getNationalIdEncrypted());
        String taxId = cipher.decrypt(entity.getTaxIdEncrypted());
        String bankAccount = cipher.decrypt(entity.getBankAccountEncrypted());
        String vietQrUrl = bankLookupService.buildVietQrImageUrl(entity.getBankCode(), bankAccount, entity.getAccountHolderName());
        return new RevealedTaxVerificationView(
            entity.getId(),
            nationalId,
            taxId,
            entity.getBankCode(),
            entity.getBankName(),
            bankAccount,
            entity.getAccountHolderName(),
            vietQrUrl,
            TAX_PORTAL_LOOKUP_URL
        );
    }

    private MyTaxVerificationView toMyView(User instructor, TeacherVerification entity) {
        String fullName = buildFullName(instructor);
        boolean lookupEnabled = bankLookupService.isProviderEnabled();
        if (entity == null) {
            return new MyTaxVerificationView(
                null,
                STATUS_UNVERIFIED,
                false,
                null,
                null,
                null,
                null,
                null,
                null,
                fullName,
                lookupEnabled,
                null,
                DEFAULT_POLICY_VERSION,
                null,
                null,
                null,
                null
            );
        }
        return new MyTaxVerificationView(
            entity.getId(),
            entity.getVerificationStatus() == null ? STATUS_UNVERIFIED : entity.getVerificationStatus(),
            true,
            cipher.decryptAndMask(entity.getNationalIdEncrypted()),
            cipher.decryptAndMask(entity.getTaxIdEncrypted()),
            entity.getBankCode(),
            entity.getBankName(),
            cipher.decryptAndMask(entity.getBankAccountEncrypted()),
            entity.getAccountHolderName(),
            fullName,
            lookupEnabled,
            entity.getConsentAcceptedAt(),
            entity.getConsentPolicyVersion(),
            entity.getSubmittedAt(),
            entity.getReviewedAt(),
            entity.getApprovedAt(),
            entity.getRejectionReason()
        );
    }

    private AdminTaxVerificationView toAdminView(TeacherVerification entity) {
        User user = entity.getUser();
        String phone = userProfileRepository.findOneByUserId(user.getId()).map(UserProfile::getPhoneNumber).orElse(null);
        return new AdminTaxVerificationView(
            entity.getId(),
            user.getId(),
            user.getLogin(),
            buildFullName(user),
            user.getEmail(),
            phone,
            entity.getVerificationStatus(),
            cipher.decryptAndMask(entity.getNationalIdEncrypted()),
            cipher.decryptAndMask(entity.getTaxIdEncrypted()),
            entity.getBankCode(),
            entity.getBankName(),
            cipher.decryptAndMask(entity.getBankAccountEncrypted()),
            entity.getAccountHolderName(),
            entity.getConsentAcceptedAt(),
            entity.getConsentPolicyVersion(),
            entity.getSubmittedAt(),
            entity.getReviewedAt(),
            entity.getApprovedAt(),
            entity.getReviewedBy() != null ? entity.getReviewedBy().getLogin() : null,
            entity.getRejectionReason()
        );
    }

    private User requireInstructorUser() {
        String login = SecurityUtils.getCurrentUserLogin().orElseThrow(() -> new AccessDeniedException("Vui lòng đăng nhập"));
        User user = userRepository
            .findOneWithAuthoritiesByLogin(login)
            .filter(User::isActivated)
            .orElseThrow(() -> new AccessDeniedException("Tài khoản không hợp lệ"));

        boolean hasRole =
            SecurityUtils.hasCurrentUserAnyOfAuthorities(AuthoritiesConstants.INSTRUCTOR, AuthoritiesConstants.ADMIN, "ROLE_TEACHER") ||
            user
                .getAuthorities()
                .stream()
                .anyMatch(
                    a ->
                        AuthoritiesConstants.INSTRUCTOR.equals(a.getName()) ||
                        AuthoritiesConstants.ADMIN.equals(a.getName()) ||
                        "ROLE_TEACHER".equals(a.getName())
                );
        if (!hasRole) {
            boolean hasInstructorProfile = userProfileRepository
                .findOneByUserId(user.getId())
                .map(p -> p.getInstructorStatus() != null)
                .orElse(false);
            if (!hasInstructorProfile) {
                throw new AccessDeniedException("Chỉ tài khoản giảng viên mới được cập nhật hồ sơ thuế & ngân hàng");
            }
        }
        return user;
    }

    private User requireAdminUser() {
        String login = SecurityUtils.getCurrentUserLogin().orElseThrow(() -> new AccessDeniedException("Yêu cầu quyền quản trị viên"));
        User admin = userRepository
            .findOneWithAuthoritiesByLogin(login)
            .orElseThrow(() -> new AccessDeniedException("Không tìm thấy tài khoản quản trị"));
        boolean isAdmin =
            SecurityUtils.hasCurrentUserThisAuthority(AuthoritiesConstants.ADMIN) ||
            admin
                .getAuthorities()
                .stream()
                .anyMatch(a -> AuthoritiesConstants.ADMIN.equals(a.getName()));
        if (!isAdmin) {
            throw new AccessDeniedException("Chỉ quản trị viên mới có quyền duyệt hồ sơ thuế & ngân hàng");
        }
        return admin;
    }

    private void notifyAdminsOnSubmission(User instructor, Long verificationId) {
        try {
            List<User> admins = entityManager
                .createQuery("select distinct u from User u join u.authorities a where a.name = :role", User.class)
                .setParameter("role", AuthoritiesConstants.ADMIN)
                .getResultList();
            String instructorName = buildFullName(instructor);
            for (User admin : admins) {
                notificationService.createAndSendNotification(
                    admin,
                    "Yêu cầu duyệt hồ sơ thuế & ngân hàng",
                    "Giảng viên " + instructorName + " vừa cập nhật thông tin CCCD/MST và tài khoản ngân hàng.",
                    NotificationCategory.FINANCE,
                    "TEACHER_TAX_SUBMITTED",
                    "/admin/instructor-applications?tab=tax",
                    "TEACHER_VERIFICATION",
                    verificationId
                );
            }
        } catch (Exception ex) {
            LOG.warn("Could not send admin notification for teacher tax verification id={}", verificationId);
        }
    }

    private void notifyInstructorDecision(User instructor, String title, String message, String type, Long verificationId) {
        if (instructor == null) return;
        try {
            notificationService.createAndSendNotification(
                instructor,
                title,
                message,
                NotificationCategory.FINANCE,
                type,
                "/account/settings#tax-bank-verification",
                "TEACHER_VERIFICATION",
                verificationId
            );
        } catch (Exception ex) {
            LOG.warn("Could not send instructor notification for teacher tax verification id={}", verificationId);
        }
    }

    private void recordAudit(User actor, String action, Long targetId, String detail, String ipAddress, String userAgent) {
        AuditLog log = new AuditLog();
        log.setActor(actor);
        log.setAction(action);
        log.setTargetEntity("TEACHER_VERIFICATION");
        log.setTargetId(String.valueOf(targetId));
        log.setIpAddress(truncate(ipAddress, 50));
        String agent = userAgent == null || userAgent.isBlank() ? "Unknown" : truncate(userAgent, 200);
        log.setDetails("Device: " + agent + "; Details: " + detail);
        log.setOccurredAt(Instant.now());
        auditLogRepository.save(log);
    }

    private static String buildFullName(User user) {
        if (user == null) return "";
        String full = (
            (user.getFirstName() != null ? user.getFirstName() : "") +
            " " +
            (user.getLastName() != null ? user.getLastName() : "")
        ).trim();
        return full.isEmpty() ? (user.getLogin() == null ? "" : user.getLogin()) : full;
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) return null;
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
