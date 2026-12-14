package com.lumi.service;

import com.lumi.domain.AuditLog;
import com.lumi.domain.ParentStudentLink;
import com.lumi.domain.User;
import com.lumi.domain.UserProfile;
import com.lumi.repository.AuditLogRepository;
import com.lumi.repository.ParentStudentLinkRepository;
import com.lumi.repository.UserProfileRepository;
import com.lumi.security.AuthoritiesConstants;
import com.lumi.service.dto.studyClass.ClassExamDTO.MonitoringConsent;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class MonitoringConsentService {

    public static final String VERSION = "2026-12-08-v1";
    private static final String NOTICE =
        "Trong bài kiểm tra, Lumi ghi nhận tín hiệu hoạt động và các sự kiện như chuyển tab hoặc thoát toàn màn hình. " +
        "Giáo viên xem được dữ liệu giám sát và phụ huynh đã đồng ý có thể xem nhật ký, nhận cảnh báo. " +
        "Bạn có thể thu hồi đồng ý bất cứ lúc nào.";

    private final ParentStudentLinkRepository links;
    private final UserProfileRepository profiles;
    private final AuditLogRepository auditLogs;

    public MonitoringConsentService(ParentStudentLinkRepository links, UserProfileRepository profiles, AuditLogRepository auditLogs) {
        this.links = links;
        this.profiles = profiles;
        this.auditLogs = auditLogs;
    }

    public static boolean verifiedLink(ParentStudentLink link) {
        return "LINKED".equals(link.getStatus()) && link.getRevokedAt() == null && "CONFIRMED".equals(link.getGuardianVerificationStatus());
    }

    public static boolean hasConsent(ParentStudentLink link) {
        return (
            verifiedLink(link) &&
            link.getParent() != null &&
            link.getParent().isActivated() &&
            link.getMonitoringConsentedAt() != null &&
            link.getMonitoringConsentRevokedAt() == null &&
            VERSION.equals(link.getMonitoringConsentVersion())
        );
    }

    public MonitoringConsent status(ParentStudentLink link) {
        return new MonitoringConsent(link.getId(), hasConsent(link), verifiedLink(link), VERSION, NOTICE);
    }

    public boolean mayMonitor(Long studentId) {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        boolean oldEnough = profiles
            .findOneByUserId(studentId)
            .map(UserProfile::getBirthDate)
            .filter(birthDate -> !birthDate.isAfter(today.minusYears(16)))
            .isPresent();
        return oldEnough || links.findActiveParentsByStudentId(studentId, "LINKED").stream().anyMatch(MonitoringConsentService::hasConsent);
    }

    @Transactional
    public MonitoringConsent update(User parent, Long linkId, boolean grant, String version) {
        ParentStudentLink link = links
            .findOwnedForMonitoringConsent(linkId, parent.getId())
            .filter(item -> "LINKED".equals(item.getStatus()) && item.getRevokedAt() == null)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy liên kết còn hiệu lực."));
        if (
            grant &&
            (!verifiedLink(link) ||
                !link.getStudent().isActivated() ||
                link
                    .getStudent()
                    .getAuthorities()
                    .stream()
                    .noneMatch(role -> AuthoritiesConstants.STUDENT.equals(role.getName())))
        ) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cần xác minh liên kết phụ huynh và học sinh trước khi đồng ý.");
        }
        if (grant && !VERSION.equals(version)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Nội dung đồng ý đã thay đổi. Vui lòng tải lại trang.");
        }
        if (grant ? hasConsent(link) : link.getMonitoringConsentedAt() == null || link.getMonitoringConsentRevokedAt() != null) {
            return status(link);
        }

        Instant now = Instant.now();
        if (grant) {
            link.grantMonitoringConsent(now, VERSION);
        } else {
            link.revokeMonitoringConsent(now);
        }
        auditLogs.save(
            new AuditLog()
                .actor(parent)
                .action(grant ? "EXAM_MONITORING_CONSENT_GRANTED" : "EXAM_MONITORING_CONSENT_REVOKED")
                .targetEntity("ParentStudentLink")
                .targetId(linkId.toString())
                .details("version=" + link.getMonitoringConsentVersion())
                .occurredAt(now)
        );
        return status(link);
    }
}
