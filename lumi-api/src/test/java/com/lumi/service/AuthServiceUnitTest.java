package com.lumi.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.lumi.domain.AuthSession;
import com.lumi.domain.Authority;
import com.lumi.domain.User;
import com.lumi.domain.UserProfile;
import com.lumi.repository.*;
import com.lumi.security.AuthoritiesConstants;
import com.lumi.security.TokenProvider;
import com.lumi.service.dto.auth.AuthResponseDTO;
import com.lumi.service.dto.auth.ParentRegisterRequestDTO;
import com.lumi.service.dto.auth.RegisterRequestDTO;
import com.lumi.web.rest.errors.BadRequestAlertException;
import com.lumi.web.rest.vm.Login2faVM;
import com.lumi.web.rest.vm.LoginVM;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.CacheManager;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.config.annotation.authentication.builders.AuthenticationManagerBuilder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Unit Test for {@link AuthService} technical helper logic.
 * Covers Phase 3.1 Unit Testing scope for Student Registration:
 * TC-REG-STU-UT-026.
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceUnitTest {

    @Mock
    private AuthenticationManagerBuilder authenticationManagerBuilder;

    @Mock
    private TokenProvider tokenProvider;

    @Mock
    private UserRepository userRepository;

    @Mock
    private UserProfileRepository userProfileRepository;

    @Mock
    private TeacherVerificationRepository teacherVerificationRepository;

    @Mock
    private AuthSessionRepository authSessionRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private AuthorityRepository authorityRepository;

    @Mock
    private CacheManager cacheManager;

    @Mock
    private OtpService otpService;

    @Mock
    private MailService mailService;

    @Mock
    private EmailOtpRepository emailOtpRepository;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(
            authenticationManagerBuilder,
            tokenProvider,
            userRepository,
            userProfileRepository,
            teacherVerificationRepository,
            authSessionRepository,
            passwordEncoder,
            authorityRepository,
            cacheManager,
            otpService,
            mailService,
            emailOtpRepository,
            eventPublisher
        );
    }

    @Test
    @DisplayName("Generic registration cannot create a student without a grade")
    @Tag("UT-026")
    void UT026_nullRole_shouldDefaultToRoleStudent() {
        RegisterRequestDTO vm = new RegisterRequestDTO();
        assertThatThrownBy(() -> authService.register(vm, "test-client-device")).isInstanceOf(BadRequestAlertException.class);
        verify(userRepository, never()).saveAndFlush(any(User.class));
    }

    @Test
    @DisplayName("Blank student role cannot bypass the parent-code requirement")
    @Tag("UT-026")
    void UT026_emptyOrBlankRole_shouldDefaultToRoleStudent() {
        RegisterRequestDTO vm = new RegisterRequestDTO();
        vm.setRole("   ");
        assertThatThrownBy(() -> authService.register(vm, "test-client-device")).isInstanceOf(BadRequestAlertException.class);
        verify(userRepository, never()).saveAndFlush(any(User.class));
    }

    @Test
    void parentRegistrationUsesCanonicalParentRole() {
        ParentRegisterRequestDTO request = new ParentRegisterRequestDTO();
        request.setUsername("new_parent");
        request.setEmail("new.parent@example.test");
        request.setPassword("password123");
        request.setFirstName("Parent");
        request.setLastName("Demo");
        request.setBirthDate(LocalDate.of(1985, 1, 1));
        request.setRole(AuthoritiesConstants.PARENT);

        when(passwordEncoder.encode("password123")).thenReturn("encoded");
        Authority base = new Authority();
        base.setName(AuthoritiesConstants.USER);
        Authority parent = new Authority();
        parent.setName(AuthoritiesConstants.PARENT);
        when(authorityRepository.findById(AuthoritiesConstants.USER)).thenReturn(Optional.of(base));
        when(authorityRepository.findById(AuthoritiesConstants.PARENT)).thenReturn(Optional.of(parent));
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            user.setId(103L);
            return user;
        });
        when(userProfileRepository.saveAndFlush(any(UserProfile.class))).thenAnswer(invocation -> invocation.getArgument(0));

        authService.registerParents(request, "browser");

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getAuthorities().stream().map(Authority::getName)).containsExactlyInAnyOrder(
            AuthoritiesConstants.USER,
            AuthoritiesConstants.PARENT
        );
        verify(authorityRepository, never()).findById(AuthoritiesConstants.PARENTS);
    }

    @Test
    void parentRegistrationRejectsStudentRole() {
        ParentRegisterRequestDTO request = new ParentRegisterRequestDTO();
        request.setUsername("new_parent");
        request.setRole(AuthoritiesConstants.STUDENT);

        assertThatThrownBy(() -> authService.registerParents(request, "browser")).isInstanceOf(BadRequestAlertException.class);
        verify(userRepository, never()).saveAndFlush(any(User.class));
    }

    @Test
    void successfulLoginRecordsAuditAndReturnsProfile() {
        User user = activeUser();
        UserProfile profile = new UserProfile();
        profile.setIs2faEnabled(false);
        when(userRepository.findOneWithAuthoritiesByLogin("student")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("secret", "encoded")).thenReturn(true);
        when(userProfileRepository.findOneByUserId(42L)).thenReturn(Optional.of(profile));
        when(teacherVerificationRepository.findOneByUserId(42L)).thenReturn(Optional.empty());
        when(tokenProvider.createSession(user, "browser")).thenReturn(new AuthSession().id(7L).refreshToken("refresh"));
        when(tokenProvider.createAccessToken(user, 7L)).thenReturn("access");

        LoginVM request = new LoginVM();
        request.setUsername("student");
        request.setPassword("secret");
        AuthResponseDTO response = authService.login(request, "browser", "192.0.2.1");

        assertThat(response.getAccessToken()).isEqualTo("access");
        assertThat(response.getRefreshToken()).isEqualTo("refresh");
        assertThat(response.getUser().getProfile()).isNotNull();
        ArgumentCaptor<LoginSucceededEvent> event = ArgumentCaptor.forClass(LoginSucceededEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue()).isEqualTo(new LoginSucceededEvent(42L, "192.0.2.1", "browser"));
    }

    @Test
    void twoFactorChallengeDoesNotRecordLoginBeforeVerification() {
        User user = activeUser();
        UserProfile profile = new UserProfile();
        profile.setIs2faEnabled(true);
        when(userRepository.findOneWithAuthoritiesByLogin("student")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("secret", "encoded")).thenReturn(true);
        when(userProfileRepository.findOneByUserId(42L)).thenReturn(Optional.of(profile));
        when(otpService.startLoginChallenge(user, false, "192.0.2.1")).thenReturn("challenge");

        LoginVM request = new LoginVM();
        request.setUsername("student");
        request.setPassword("secret");
        AuthResponseDTO response = authService.login(request, "browser", "192.0.2.1");

        assertThat(response.getIs2faRequired()).isTrue();
        verifyNoInteractions(eventPublisher);
        verify(tokenProvider, never()).createSession(any(), any());
    }

    @Test
    void completedTwoFactorLoginRecordsAuditAndReturnsProfile() {
        User user = activeUser();
        UserProfile profile = new UserProfile();
        profile.setIs2faEnabled(true);
        when(otpService.verifyLoginChallenge("challenge", "123456")).thenReturn(new OtpService.VerifiedLogin(user, false));
        when(userProfileRepository.findOneByUserId(42L)).thenReturn(Optional.of(profile));
        when(teacherVerificationRepository.findOneByUserId(42L)).thenReturn(Optional.empty());
        when(tokenProvider.createSession(user, "browser")).thenReturn(new AuthSession().id(8L).refreshToken("refresh"));
        when(tokenProvider.createAccessToken(user, 8L)).thenReturn("access");

        Login2faVM request = new Login2faVM();
        request.setChallengeId("challenge");
        request.setOtpCode("123456");
        AuthResponseDTO response = authService.login2fa(request, "browser", "192.0.2.1");

        assertThat(response.getAccessToken()).isEqualTo("access");
        assertThat(response.getUser().getProfile()).isNotNull();
        ArgumentCaptor<LoginSucceededEvent> event = ArgumentCaptor.forClass(LoginSucceededEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue()).isEqualTo(new LoginSucceededEvent(42L, "192.0.2.1", "browser"));
    }

    private User activeUser() {
        User user = new User();
        user.setId(42L);
        user.setLogin("student");
        user.setEmail("student@example.com");
        user.setPassword("encoded");
        user.setActivated(true);
        return user;
    }
}
