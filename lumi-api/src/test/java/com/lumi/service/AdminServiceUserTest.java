package com.lumi.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lumi.config.Constants;
import com.lumi.domain.Authority;
import com.lumi.domain.User;
import com.lumi.domain.enumeration.InstructorApplicationStatus;
import com.lumi.domain.enumeration.Role;
import com.lumi.repository.AuthorityRepository;
import com.lumi.repository.UserProfileRepository;
import com.lumi.repository.UserRepository;
import com.lumi.security.AuthoritiesConstants;
import com.lumi.service.dto.AdminInstructorProfileDTO;
import com.lumi.service.dto.AdminUserDTO;
import com.lumi.web.rest.errors.BadRequestAlertException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class AdminServiceUserTest {

    @Mock
    private UserRepository users;

    @Mock
    private UserProfileRepository profiles;

    @Mock
    private AuthorityRepository authorities;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private UserService userService;

    @InjectMocks
    private AdminService service;

    @Test
    void createsStudentWhenOnlyBasicRoleIsRequested() {
        AdminUserDTO request = new AdminUserDTO();
        request.setLogin("learner");
        request.setEmail("learner@example.com");
        request.setAuthorities(Set.of(AuthoritiesConstants.USER));
        when(passwordEncoder.encode(any(String.class))).thenReturn("encoded-password");
        when(authorities.findById(AuthoritiesConstants.USER)).thenReturn(Optional.of(new Authority().name(AuthoritiesConstants.USER)));
        when(authorities.findById(AuthoritiesConstants.STUDENT)).thenReturn(
            Optional.of(new Authority().name(AuthoritiesConstants.STUDENT))
        );
        when(users.save(any(User.class))).thenAnswer(call -> call.getArgument(0));

        User created = service.createUser(request);

        assertThat(created.getAuthorities())
            .extracting(Authority::getName)
            .containsExactlyInAnyOrder(AuthoritiesConstants.USER, AuthoritiesConstants.STUDENT);
        assertThat(created.isActivated()).isTrue();
        assertThat(created.getPassword()).isEqualTo("encoded-password");
        verify(passwordEncoder).encode(Constants.ADMIN_CREATED_USER_PASSWORD);
        assertThat(created.getResetKey()).isNull();
    }

    @Test
    void createsActiveInstructorWithProfile() {
        AdminUserDTO request = new AdminUserDTO();
        request.setLogin("instructor");
        request.setEmail("instructor@example.com");
        request.setFirstName("Instructor");
        request.setLastName("Demo");
        request.setAuthorities(Set.of(AuthoritiesConstants.USER, AuthoritiesConstants.INSTRUCTOR));
        request.setInstructorProfile(
            new AdminInstructorProfileDTO("0901234567", LocalDate.of(1990, 1, 1), "School", 6, List.of("Toán học"), 5, "Bio")
        );
        when(passwordEncoder.encode(Constants.ADMIN_CREATED_USER_PASSWORD)).thenReturn("encoded-password");
        when(authorities.findById(AuthoritiesConstants.USER)).thenReturn(Optional.of(new Authority().name(AuthoritiesConstants.USER)));
        when(authorities.findById(AuthoritiesConstants.INSTRUCTOR)).thenReturn(
            Optional.of(new Authority().name(AuthoritiesConstants.INSTRUCTOR))
        );
        when(users.save(any(User.class))).thenAnswer(call -> call.getArgument(0));

        User created = service.createUser(request);

        assertThat(created.isActivated()).isTrue();
        verify(profiles).save(
            org.mockito.ArgumentMatchers.argThat(
                profile ->
                    profile.getUser() == created &&
                    profile.getInstructorStatus() == InstructorApplicationStatus.ACTIVE &&
                    "0901234567".equals(profile.getPhoneNumber()) &&
                    profile.getGradeLevel() == 6 &&
                    profile.getInstructorReviewedAt() != null
            )
        );
    }

    @Test
    void rejectsInstructorWithoutProfile() {
        AdminUserDTO request = new AdminUserDTO();
        request.setLogin("instructor");
        request.setAuthorities(Set.of(AuthoritiesConstants.USER, AuthoritiesConstants.INSTRUCTOR));
        when(authorities.findById(AuthoritiesConstants.USER)).thenReturn(Optional.of(new Authority().name(AuthoritiesConstants.USER)));
        when(authorities.findById(AuthoritiesConstants.INSTRUCTOR)).thenReturn(
            Optional.of(new Authority().name(AuthoritiesConstants.INSTRUCTOR))
        );

        assertThatThrownBy(() -> service.createUser(request)).isInstanceOf(BadRequestAlertException.class);
        verify(users, never()).save(any(User.class));
    }

    @Test
    void createsReviewerWithBasicRole() {
        AdminUserDTO request = new AdminUserDTO();
        request.setLogin("reviewer");
        request.setAuthorities(Set.of(AuthoritiesConstants.USER, AuthoritiesConstants.REVIEWER));
        when(passwordEncoder.encode(any(String.class))).thenReturn("encoded-password");
        when(authorities.findById(AuthoritiesConstants.USER)).thenReturn(Optional.of(new Authority().name(AuthoritiesConstants.USER)));
        when(authorities.findById(AuthoritiesConstants.REVIEWER)).thenReturn(
            Optional.of(new Authority().name(AuthoritiesConstants.REVIEWER))
        );
        when(users.save(any(User.class))).thenAnswer(call -> call.getArgument(0));

        User created = service.createUser(request);

        assertThat(created.getAuthorities())
            .extracting(Authority::getName)
            .containsExactlyInAnyOrder(AuthoritiesConstants.USER, AuthoritiesConstants.REVIEWER);
    }

    @Test
    void rejectsMoreThanOneBusinessRole() {
        AdminUserDTO request = new AdminUserDTO();
        request.setLogin("learner");
        request.setAuthorities(Set.of(AuthoritiesConstants.STUDENT, AuthoritiesConstants.INSTRUCTOR));

        assertThatThrownBy(() -> service.createUser(request)).isInstanceOf(BadRequestAlertException.class);
        verify(users, never()).save(any(User.class));
    }

    @Test
    void rejectsCreationOfAnotherAdmin() {
        AdminUserDTO request = new AdminUserDTO();
        request.setLogin("another-admin");
        request.setAuthorities(Set.of(AuthoritiesConstants.ADMIN));

        assertThatThrownBy(() -> service.createUser(request)).isInstanceOf(BadRequestAlertException.class);
        verify(users, never()).save(any(User.class));
    }

    @Test
    void onlyOffersNonAdminRolesForCreation() {
        assertThat(service.getManagedRoles()).containsExactly(
            AuthoritiesConstants.INSTRUCTOR,
            AuthoritiesConstants.STUDENT,
            AuthoritiesConstants.PARENT,
            AuthoritiesConstants.REVIEWER
        );
    }

    @Test
    void canTemporarilyLockAnOrdinaryAccount() {
        User learner = user(3L, "learner", AuthoritiesConstants.STUDENT);
        when(users.findOneWithAuthoritiesByLogin("learner")).thenReturn(Optional.of(learner));
        when(users.save(learner)).thenReturn(learner);

        AdminUserDTO updated = service.setUserActivation("learner", false);

        assertThat(updated.isActivated()).isFalse();
        verify(users).save(learner);
        verify(userService, times(2)).clearUserCaches(learner);
    }

    @Test
    void canReactivateAnOrdinaryAccount() {
        User learner = user(3L, "learner", AuthoritiesConstants.STUDENT);
        learner.setActivated(false);
        when(users.findOneWithAuthoritiesByLogin("learner")).thenReturn(Optional.of(learner));
        when(users.save(learner)).thenReturn(learner);

        assertThat(service.setUserActivation("learner", true).isActivated()).isTrue();
    }

    @Test
    void cannotChangeAdminActivation() {
        User admin = user(1L, "admin", AuthoritiesConstants.ADMIN);
        when(users.findOneWithAuthoritiesByLogin("admin")).thenReturn(Optional.of(admin));

        assertThatThrownBy(() -> service.setUserActivation("admin", false)).isInstanceOf(BadRequestAlertException.class);
        verify(users, never()).save(any(User.class));
    }

    @Test
    void cannotChangeMissingAccountActivation() {
        assertThatThrownBy(() -> service.setUserActivation("missing", false)).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void searchesUsersWithRoleAndEscapedCaseInsensitiveTerm() {
        User learner = user(3L, "learner", AuthoritiesConstants.STUDENT);
        PageRequest pageable = PageRequest.of(0, 10);
        when(users.findAllByManagedRoleAndSearch("ROLE_STUDENT", "%lucia!%!_%", pageable)).thenReturn(new PageImpl<>(List.of(learner)));

        assertThat(service.getAllUsers(Role.ROLE_STUDENT, "  LuCiA%_  ", pageable).getContent())
            .extracting(AdminUserDTO::getLogin)
            .containsExactly("learner");
    }

    @Test
    void searchesReviewerAccounts() {
        User reviewer = user(4L, "reviewer", AuthoritiesConstants.REVIEWER);
        PageRequest pageable = PageRequest.of(0, 10);
        when(users.findAllByManagedRoleAndSearch("ROLE_REVIEWER", "%", pageable)).thenReturn(new PageImpl<>(List.of(reviewer)));

        assertThat(service.getAllUsers(Role.ROLE_REVIEWER, null, pageable).getContent())
            .extracting(AdminUserDTO::getLogin)
            .containsExactly("reviewer");
    }

    private User user(Long id, String login, String role) {
        User user = new User();
        user.setId(id);
        user.setLogin(login);
        user.setActivated(true);
        user.setAuthorities(Set.of(new Authority().name(role)));
        return user;
    }
}
