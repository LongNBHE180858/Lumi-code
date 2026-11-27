package com.lumi.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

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
import com.lumi.service.dto.auth.PrimaryStudentRegisterRequestDTO;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class ParentStudentRegistrationServiceTest {

    @Mock
    UserRepository users;

    @Mock
    UserProfileRepository profiles;

    @Mock
    AuthorityRepository authorities;

    @Mock
    EmailOtpRepository codes;

    @Mock
    ParentStudentLinkRepository links;

    @Mock
    PasswordEncoder passwords;

    @Test
    void primaryStudentIsCreatedWithoutEmailAndLinkedUsingCodeOnce() {
        OtpDigest digest = new OtpDigest("a-secret-long-enough-for-parent-code-tests-123456");
        ParentStudentRegistrationService service = new ParentStudentRegistrationService(
            users,
            profiles,
            authorities,
            codes,
            links,
            passwords,
            digest
        );
        String parentCode = UUID.randomUUID().toString();
        String hash = digest.hash(parentCode);
        EmailOtp token = new EmailOtp();
        token.setEmail("parent@example.test");
        token.setOtpCode(hash);
        token.setPurpose(OtpPurpose.PARENT_LINK);
        token.setIsUsed(false);
        token.setExpiresAt(Instant.now().plusSeconds(3600));
        when(codes.findChallengeForUpdate(hash.substring(0, 36), OtpPurpose.PARENT_LINK)).thenReturn(Optional.of(token));

        Authority parentRole = new Authority();
        parentRole.setName(AuthoritiesConstants.PARENT);
        User parent = new User();
        parent.setId(10L);
        parent.setActivated(true);
        parent.setAuthorities(new HashSet<>(java.util.Set.of(parentRole)));
        when(users.findOneByEmailIgnoreCase("parent@example.test")).thenReturn(Optional.of(parent));
        when(users.findOneByLogin("child_one")).thenReturn(Optional.empty());

        Authority baseRole = new Authority();
        baseRole.setName(AuthoritiesConstants.USER);
        Authority studentRole = new Authority();
        studentRole.setName(AuthoritiesConstants.STUDENT);
        when(authorities.findById(AuthoritiesConstants.USER)).thenReturn(Optional.of(baseRole));
        when(authorities.findById(AuthoritiesConstants.STUDENT)).thenReturn(Optional.of(studentRole));
        when(passwords.encode("strong-pass-123")).thenReturn("encoded");
        when(users.saveAndFlush(any(User.class))).thenAnswer(invocation -> {
            User student = invocation.getArgument(0);
            student.setId(20L);
            return student;
        });
        when(profiles.saveAndFlush(any(UserProfile.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(links.saveAndFlush(any(ParentStudentLink.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var request = new PrimaryStudentRegisterRequestDTO(
            "child_one",
            "strong-pass-123",
            "An",
            "Nguyen",
            LocalDate.now().minusYears(6),
            1,
            "Trường Tiểu học",
            parentCode,
            "vi"
        );
        var result = service.registerPrimaryStudent(request);

        ArgumentCaptor<User> savedUser = ArgumentCaptor.forClass(User.class);
        ArgumentCaptor<ParentStudentLink> savedLink = ArgumentCaptor.forClass(ParentStudentLink.class);
        verify(users).saveAndFlush(savedUser.capture());
        verify(links).saveAndFlush(savedLink.capture());
        assertThat(savedUser.getValue().getEmail()).isNull();
        assertThat(savedUser.getValue().isActivated()).isTrue();
        assertThat(savedLink.getValue().getParent()).isSameAs(parent);
        assertThat(savedLink.getValue().getStudent()).isSameAs(savedUser.getValue());
        assertThat(savedLink.getValue().getStatus()).isEqualTo("LINKED");
        assertThat(token.getIsUsed()).isTrue();
        assertThat(result.login()).isEqualTo("child_one");

        assertThatThrownBy(() -> service.registerPrimaryStudent(request)).isInstanceOf(ResponseStatusException.class);
        verify(users, times(1)).saveAndFlush(any(User.class));
    }

    @Test
    void expiredCodeCannotCreateStudent() {
        OtpDigest digest = new OtpDigest("a-secret-long-enough-for-parent-code-tests-123456");
        ParentStudentRegistrationService service = new ParentStudentRegistrationService(
            users,
            profiles,
            authorities,
            codes,
            links,
            passwords,
            digest
        );
        String parentCode = UUID.randomUUID().toString();
        String hash = digest.hash(parentCode);
        EmailOtp token = new EmailOtp();
        token.setOtpCode(hash);
        token.setIsUsed(false);
        token.setExpiresAt(Instant.now().minusSeconds(1));
        when(codes.findChallengeForUpdate(eq(hash.substring(0, 36)), eq(OtpPurpose.PARENT_LINK))).thenReturn(Optional.of(token));
        var request = new PrimaryStudentRegisterRequestDTO(
            "child_two",
            "strong-pass-123",
            "An",
            "Nguyen",
            LocalDate.now().minusYears(6),
            1,
            null,
            parentCode,
            "vi"
        );

        assertThatThrownBy(() -> service.registerPrimaryStudent(request)).isInstanceOf(ResponseStatusException.class);
        verify(users, never()).saveAndFlush(any(User.class));
        verify(links, never()).saveAndFlush(any(ParentStudentLink.class));
    }
}
