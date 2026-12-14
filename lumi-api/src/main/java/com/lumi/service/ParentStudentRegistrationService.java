package com.lumi.service;

import com.lumi.config.Constants;
import com.lumi.domain.Authority;
import com.lumi.domain.EmailOtp;
import com.lumi.domain.ParentStudentLink;
import com.lumi.domain.User;
import com.lumi.domain.UserProfile;
import com.lumi.domain.enumeration.OtpPurpose;
import com.lumi.repository.AuthorityRepository;
import com.lumi.repository.EmailOtpRepository;
import com.lumi.repository.ParentStudentLinkRepository;
import com.lumi.repository.UserProfileRepository;
import com.lumi.repository.UserRepository;
import com.lumi.security.AuthoritiesConstants;
import com.lumi.security.OtpDigest;
import com.lumi.security.SecurityUtils;
import com.lumi.service.dto.auth.PrimaryStudentRegisterRequestDTO;
import com.lumi.web.rest.errors.LoginAlreadyUsedException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class ParentStudentRegistrationService {

    private static final Duration CODE_LIFETIME = Duration.ofHours(24);
    private static final String LINK_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final UserRepository users;
    private final UserProfileRepository profiles;
    private final AuthorityRepository authorities;
    private final EmailOtpRepository codes;
    private final ParentStudentLinkRepository links;
    private final PasswordEncoder passwords;
    private final OtpDigest digest;
    private final SecureRandom random = new SecureRandom();

    public ParentStudentRegistrationService(
        UserRepository users,
        UserProfileRepository profiles,
        AuthorityRepository authorities,
        EmailOtpRepository codes,
        ParentStudentLinkRepository links,
        PasswordEncoder passwords,
        OtpDigest digest
    ) {
        this.users = users;
        this.profiles = profiles;
        this.authorities = authorities;
        this.codes = codes;
        this.links = links;
        this.passwords = passwords;
        this.digest = digest;
    }

    public record LinkCode(String code, Instant expiresAt) {}

    public record RegisteredStudent(Long id, String login) {}

    public LinkCode createParentCode() {
        String login = SecurityUtils.getCurrentUserLogin().orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        User parent = users.findForOrderCreation(login).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (!parent.isActivated() || parent.getEmail() == null || !hasRole(parent, AuthoritiesConstants.PARENT)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ phụ huynh đã xác thực được tạo mã liên kết.");
        }

        String email = parent.getEmail().toLowerCase(Locale.ROOT);
        Instant now = Instant.now();
        codes.findTopByEmailIgnoreCaseAndPurposeOrderByCreatedAtDesc(email, OtpPurpose.PARENT_LINK).ifPresent(previous -> {
            if (previous.getCreatedAt().plusSeconds(60).isAfter(now)) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Vui lòng đợi 60 giây trước khi tạo mã mới.");
            }
        });
        codes.invalidateUnused(email, OtpPurpose.PARENT_LINK);

        String code = UUID.randomUUID().toString();
        String codeHash = digest.hash(code);
        EmailOtp token = new EmailOtp();
        token.setEmail(email);
        token.setPurpose(OtpPurpose.PARENT_LINK);
        token.setOtpCode(codeHash);
        token.setLoginChallengeId(codeHash.substring(0, 36));
        token.setCreatedAt(now);
        token.setExpiresAt(now.plus(CODE_LIFETIME));
        token.setIsUsed(false);
        token.setFailedAttempts(0);
        codes.saveAndFlush(token);
        return new LinkCode(code, token.getExpiresAt());
    }

    public RegisteredStudent registerPrimaryStudent(PrimaryStudentRegisterRequestDTO request) {
        LocalDate today = LocalDate.now();
        if (request.birthDate().isAfter(today)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ngày sinh không hợp lệ.");
        }
        long age = ChronoUnit.YEARS.between(request.birthDate(), today);
        if (age < 5 || age > 13 || Math.abs(age - (request.gradeLevel() + 5L)) > 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tuổi và khối lớp tiểu học không phù hợp.");
        }
        EmailOtp token = requireParentCode(request.parentCode());
        User parent = requireParent(token);
        Instant now = Instant.now();

        String login = request.username().trim().toLowerCase(Locale.ROOT);
        if (users.findOneByLogin(login).isPresent()) {
            throw new LoginAlreadyUsedException();
        }
        Authority base = authorities.findById(AuthoritiesConstants.USER).orElseThrow();
        Authority studentRole = authorities.findById(AuthoritiesConstants.STUDENT).orElseThrow();
        User student = new User();
        student.setLogin(login);
        student.setPassword(passwords.encode(request.password()));
        student.setFirstName(request.firstName().trim());
        student.setLastName(request.lastName().trim());
        student.setEmail(null);
        student.setActivated(true);
        student.setLangKey(request.langKey() == null ? Constants.DEFAULT_LANGUAGE : request.langKey());
        student.setAuthorities(new HashSet<>(Set.of(base, studentRole)));
        student = users.saveAndFlush(student);

        UserProfile profile = new UserProfile();
        profile.setUser(student);
        profile.setBirthDate(request.birthDate());
        profile.setGradeLevel(request.gradeLevel());
        profile.setSchoolName(request.schoolName() == null ? null : request.schoolName().trim());
        profile.setIs2faEnabled(false);
        profile.setUpdatedAt(now);
        profiles.saveAndFlush(profile);

        saveLink(parent, student, token, now);
        return new RegisteredStudent(student.getId(), student.getLogin());
    }

    public void linkExistingStudent(String code) {
        String login = SecurityUtils.getCurrentUserLogin().orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        User student = users
            .findOneByLogin(login)
            .filter(User::isActivated)
            .filter(user -> hasRole(user, AuthoritiesConstants.STUDENT))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ học sinh đang hoạt động mới được liên kết."));
        EmailOtp token = requireParentCode(code);
        User parent = requireParent(token);
        if (
            parent.getId().equals(student.getId()) ||
            links.existsByParentIdAndStudentIdAndStatusAndRevokedAtIsNull(parent.getId(), student.getId(), "LINKED")
        ) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Không thể tạo liên kết trùng hoặc liên kết chính mình.");
        }
        saveLink(parent, student, token, Instant.now());
    }

    private EmailOtp requireParentCode(String rawCode) {
        String parentCode = rawCode.trim().toLowerCase(Locale.ROOT);
        if (!parentCode.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã phụ huynh không hợp lệ hoặc đã hết hạn.");
        }
        String codeHash = digest.hash(parentCode);
        EmailOtp token = codes
            .findChallengeForUpdate(codeHash.substring(0, 36), OtpPurpose.PARENT_LINK)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã phụ huynh không hợp lệ hoặc đã hết hạn."));
        Instant now = Instant.now();
        if (
            Boolean.TRUE.equals(token.getIsUsed()) || !token.getExpiresAt().isAfter(now) || !digest.matches(parentCode, token.getOtpCode())
        ) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã phụ huynh không hợp lệ hoặc đã hết hạn.");
        }

        return token;
    }

    private User requireParent(EmailOtp token) {
        User parent = users
            .findOneByEmailIgnoreCase(token.getEmail())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tài khoản phụ huynh không hợp lệ."));
        if (!parent.isActivated() || !hasRole(parent, AuthoritiesConstants.PARENT)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tài khoản phụ huynh không hợp lệ.");
        }

        return parent;
    }

    private void saveLink(User parent, User student, EmailOtp token, Instant now) {
        ParentStudentLink link = new ParentStudentLink();
        link.setParent(parent);
        link.setStudent(student);
        link.setLinkCode(newStoredLinkCode());
        link.setStatus("LINKED");
        link.setCreatedAt(now);
        link.setLinkedAt(now);
        link.setCodeExpiresAt(token.getExpiresAt());
        link.setConfirmedAt(now);
        link.setConfirmedBy(parent);
        link.setRelationshipType("GUARDIAN");
        link.setGuardianVerificationStatus("CONFIRMED");
        links.saveAndFlush(link);

        token.setIsUsed(true);
        token.setVerifiedAt(now);
        codes.saveAndFlush(token);
    }

    private String newStoredLinkCode() {
        for (int attempt = 0; attempt < 20; attempt++) {
            StringBuilder candidate = new StringBuilder(10);
            for (int index = 0; index < 10; index++) {
                candidate.append(LINK_ALPHABET.charAt(random.nextInt(LINK_ALPHABET.length())));
            }
            String value = candidate.toString();
            if (!links.existsByLinkCode(value)) return value;
        }
        throw new IllegalStateException("Không thể tạo mã liên kết duy nhất.");
    }

    private static boolean hasRole(User user, String role) {
        return user
            .getAuthorities()
            .stream()
            .anyMatch(authority -> role.equals(authority.getName()));
    }
}
