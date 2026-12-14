package com.lumi.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.lumi.domain.AuditLog;
import com.lumi.domain.Authority;
import com.lumi.domain.ParentStudentLink;
import com.lumi.domain.User;
import com.lumi.domain.UserProfile;
import com.lumi.repository.AuditLogRepository;
import com.lumi.repository.ParentStudentLinkRepository;
import com.lumi.repository.UserProfileRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class MonitoringConsentServiceTest {

    private final ParentStudentLinkRepository links = mock(ParentStudentLinkRepository.class);
    private final UserProfileRepository profiles = mock(UserProfileRepository.class);
    private final AuditLogRepository auditLogs = mock(AuditLogRepository.class);
    private final MonitoringConsentService service = new MonitoringConsentService(links, profiles, auditLogs);

    @Test
    void consentIsSeparateFromVerifiedLinkAndStopsAfterEitherRevocation() {
        User parent = user(1L, "ROLE_PARENT");
        User student = user(2L, "ROLE_STUDENT");
        ParentStudentLink link = new ParentStudentLink()
            .id(10L)
            .parent(parent)
            .student(student)
            .status("LINKED")
            .guardianVerificationStatus("CONFIRMED");
        when(links.findOwnedForMonitoringConsent(10L, 1L)).thenReturn(Optional.of(link));
        when(links.findActiveParentsByStudentId(2L, "LINKED")).thenReturn(List.of(link));
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        when(profiles.findOneByUserId(2L)).thenReturn(Optional.of(new UserProfile().birthDate(today.minusYears(15))));

        assertThat(service.mayMonitor(2L)).isFalse();
        assertThat(service.update(parent, 10L, true, MonitoringConsentService.VERSION).granted()).isTrue();
        assertThat(service.mayMonitor(2L)).isTrue();
        assertThat(service.update(parent, 10L, false, null).granted()).isFalse();
        assertThat(service.mayMonitor(2L)).isFalse();
        assertThat(link.getStatus()).isEqualTo("LINKED");
        assertThat(service.update(parent, 10L, true, MonitoringConsentService.VERSION).granted()).isTrue();
        link.setRevokedAt(Instant.now());
        assertThat(service.mayMonitor(2L)).isFalse();
        verify(auditLogs, times(3)).save(any(AuditLog.class));
    }

    @Test
    void rejectsOtherParentAndOldNoticeWithoutRecordingConsent() {
        User owner = user(1L, "ROLE_PARENT");
        User other = user(3L, "ROLE_PARENT");
        ParentStudentLink link = new ParentStudentLink()
            .id(10L)
            .parent(owner)
            .student(user(2L, "ROLE_STUDENT"))
            .status("LINKED")
            .guardianVerificationStatus("CONFIRMED");
        when(links.findOwnedForMonitoringConsent(10L, 1L)).thenReturn(Optional.of(link));

        assertThatThrownBy(() -> service.update(other, 10L, true, MonitoringConsentService.VERSION)).isInstanceOf(
            ResponseStatusException.class
        );
        assertThatThrownBy(() -> service.update(owner, 10L, true, "old-version")).isInstanceOf(ResponseStatusException.class);
        assertThat(link.getMonitoringConsentedAt()).isNull();
        verifyNoInteractions(auditLogs);
    }

    private User user(Long id, String role) {
        User user = new User();
        user.setId(id);
        user.setActivated(true);
        user.setAuthorities(Set.of(new Authority().name(role)));
        return user;
    }
}
