package com.lumi.service;

import com.lumi.config.Constants;
import com.lumi.domain.Authority;
import com.lumi.domain.Grade;
import com.lumi.domain.Subject;
import com.lumi.domain.User;
import com.lumi.domain.UserProfile;
import com.lumi.domain.enumeration.InstructorApplicationStatus;
import com.lumi.domain.enumeration.Role;
import com.lumi.repository.AuthorityRepository;
import com.lumi.repository.GradeRepository;
import com.lumi.repository.SubjectRepository;
import com.lumi.repository.UserProfileRepository;
import com.lumi.repository.UserRepository;
import com.lumi.security.AuthoritiesConstants;
import com.lumi.security.SecurityUtils;
import com.lumi.service.dto.AdminInstructorProfileDTO;
import com.lumi.service.dto.AdminUserDTO;
import com.lumi.service.dto.GradeDTO;
import com.lumi.service.dto.InstructorApplicationDTO;
import com.lumi.service.dto.SubjectDTO;
import com.lumi.web.rest.errors.BadRequestAlertException;
import com.lumi.web.rest.errors.EmailAlreadyUsedException;
import com.lumi.web.rest.errors.LoginAlreadyUsedException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class AdminService {

    private static final Logger LOG = LoggerFactory.getLogger(AdminService.class);

    private final UserRepository userRepository;
    private final UserProfileRepository userProfileRepository;
    private final AuthorityRepository authorityRepository;
    private final PasswordEncoder passwordEncoder;
    private final UserService userService;
    private final SubjectRepository subjectRepository;
    private final GradeRepository gradeRepository;

    public AdminService(
        UserRepository userRepository,
        UserProfileRepository userProfileRepository,
        AuthorityRepository authorityRepository,
        PasswordEncoder passwordEncoder,
        UserService userService,
        SubjectRepository subjectRepository,
        GradeRepository gradeRepository
    ) {
        this.userRepository = userRepository;
        this.userProfileRepository = userProfileRepository;
        this.authorityRepository = authorityRepository;
        this.passwordEncoder = passwordEncoder;
        this.userService = userService;
        this.subjectRepository = subjectRepository;
        this.gradeRepository = gradeRepository;
    }

    @Transactional(readOnly = true)
    public List<SubjectDTO> getCatalogSubjects() {
        return subjectRepository.findAll().stream().map(this::catalogSubject).sorted(Comparator.comparing(SubjectDTO::getName)).toList();
    }

    @Transactional(readOnly = true)
    public List<GradeDTO> getCatalogGrades() {
        return gradeRepository.findAll().stream().map(this::catalogGrade).sorted(Comparator.comparing(GradeDTO::getLevel)).toList();
    }

    private String validateCatalogName(String name, int maxLength) {
        if (name == null || name.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Name is required");
        }
        name = name.trim();
        if (name.length() > maxLength) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Name is too long");
        }
        return name;
    }

    public SubjectDTO saveCatalogSubject(Long id, SubjectDTO input) {
        String name = validateCatalogName(input.getName(), 100);
        if (input.getDescription() != null && input.getDescription().length() > 5000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Description is too long");
        }
        Subject item = id == null ? new Subject() : subjectRepository.findById(id).orElseThrow(this::missingCatalog);
        boolean nameExists = subjectRepository
            .findByNameIgnoreCase(name)
            .filter(other -> id == null || !Objects.equals(other.getId(), id))
            .isPresent();
        if (nameExists) {
            throw duplicateCatalog();
        }
        item.setName(name);
        item.setDescription(input.getDescription());
        return catalogSubject(subjectRepository.save(item));
    }

    public GradeDTO saveCatalogGrade(Long id, GradeDTO input) {
        String name = validateCatalogName(input.getName(), 50);
        if (input.getLevel() == null || input.getLevel() < 1 || input.getLevel() > 12) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Grade level must be between 1 and 12");
        }
        Grade item = id == null ? new Grade() : gradeRepository.findById(id).orElseThrow(this::missingCatalog);
        boolean levelExists = gradeRepository
            .findByLevel(input.getLevel())
            .filter(other -> id == null || !Objects.equals(other.getId(), id))
            .isPresent();
        if (levelExists) {
            throw duplicateCatalog();
        }
        item.setName(name);
        item.setLevel(input.getLevel());
        return catalogGrade(gradeRepository.save(item));
    }

    private ResponseStatusException missingCatalog() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Catalog item not found");
    }

    private ResponseStatusException duplicateCatalog() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Catalog item already exists");
    }

    private SubjectDTO catalogSubject(Subject item) {
        SubjectDTO dto = new SubjectDTO();
        dto.setId(item.getId());
        dto.setName(item.getName());
        dto.setDescription(item.getDescription());
        return dto;
    }

    private GradeDTO catalogGrade(Grade item) {
        GradeDTO dto = new GradeDTO();
        dto.setId(item.getId());
        dto.setName(item.getName());
        dto.setLevel(item.getLevel());
        return dto;
    }

    public User createUser(AdminUserDTO userDTO) {
        if (userDTO.getId() != null) {
            throw new BadRequestAlertException("A new user cannot already have an ID", "userManagement", "idexists");
        }
        if (userDTO.getAuthorities() != null && userDTO.getAuthorities().contains(AuthoritiesConstants.ADMIN)) {
            throw new BadRequestAlertException("Admin accounts cannot be created", "userManagement", "adminCreationDisabled");
        }
        if (userRepository.findOneByLogin(userDTO.getLogin().toLowerCase()).isPresent()) {
            throw new LoginAlreadyUsedException();
        }
        if (userDTO.getEmail() != null && userRepository.findOneByEmailIgnoreCase(userDTO.getEmail()).isPresent()) {
            throw new EmailAlreadyUsedException();
        }
        Set<Authority> managedAuthorities = resolveManagedAuthorities(userDTO.getAuthorities());
        boolean instructor = managedAuthorities.stream().anyMatch(authority -> AuthoritiesConstants.INSTRUCTOR.equals(authority.getName()));
        AdminInstructorProfileDTO instructorProfile = userDTO.getInstructorProfile();
        if (instructor && instructorProfile == null) {
            throw new BadRequestAlertException("Instructor profile is required", "userManagement", "instructorProfileRequired");
        }
        if (!instructor && instructorProfile != null) {
            throw new BadRequestAlertException("Instructor profile requires instructor role", "userManagement", "invalidInstructorProfile");
        }
        if (instructor) {
            if (
                userDTO.getFirstName() == null ||
                userDTO.getFirstName().isBlank() ||
                userDTO.getLastName() == null ||
                userDTO.getLastName().isBlank() ||
                instructorProfile.phoneNumber() == null ||
                instructorProfile.phoneNumber().isBlank() ||
                instructorProfile.birthDate() == null ||
                instructorProfile.gradeLevel() == null ||
                instructorProfile.gradeLevel() < 1 ||
                instructorProfile.gradeLevel() > 9
            ) {
                throw new BadRequestAlertException(
                    "Instructor information is incomplete",
                    "userManagement",
                    "instructorInformationRequired"
                );
            }
            if (
                instructorProfile.birthDate().isAfter(LocalDate.now()) ||
                ChronoUnit.YEARS.between(instructorProfile.birthDate(), LocalDate.now()) < 18
            ) {
                throw new BadRequestAlertException("Instructor must be at least 18 years old", "userManagement", "instructorTooYoung");
            }
            if (userProfileRepository.existsByPhoneNumber(instructorProfile.phoneNumber().trim())) {
                throw new BadRequestAlertException("Phone number already in use", "userManagement", "phoneAlreadyUsed");
            }
        }
        User user = new User();

        user.setLogin(userDTO.getLogin().toLowerCase());
        user.setFirstName(userDTO.getFirstName());
        user.setLastName(userDTO.getLastName());

        if (userDTO.getEmail() != null) {
            user.setEmail(userDTO.getEmail().toLowerCase());
        }

        user.setImageUrl(userDTO.getImageUrl());
        user.setLangKey(userDTO.getLangKey() == null ? Constants.DEFAULT_LANGUAGE : userDTO.getLangKey());

        user.setPassword(passwordEncoder.encode(Constants.ADMIN_CREATED_USER_PASSWORD));
        user.setActivated(true);

        user.setAuthorities(managedAuthorities);

        User savedUser = userRepository.save(user);
        if (instructor) {
            UserProfile profile = new UserProfile();
            profile.setUser(savedUser);
            profile.setPhoneNumber(instructorProfile.phoneNumber().trim());
            profile.setBirthDate(instructorProfile.birthDate());
            profile.setSchoolName(instructorProfile.schoolName());
            profile.setGradeLevel(instructorProfile.gradeLevel());
            profile.setBio(instructorProfile.bio());
            profile.setIs2faEnabled(false);
            profile.setInstructorStatus(InstructorApplicationStatus.ACTIVE);
            profile.setInstructorReviewedAt(Instant.now());
            profile.setUpdatedAt(Instant.now());
            userProfileRepository.save(profile);
        }
        userService.clearUserCaches(savedUser);
        LOG.debug("Created Information for User: {}", savedUser);

        return savedUser;
    }

    @Transactional(readOnly = true)
    public Page<AdminUserDTO> getAllUsers(Role role, String search, Pageable pageable) {
        boolean hasSearch = search != null && !search.isBlank();
        String searchPattern = !hasSearch
            ? "%"
            : "%" + search.trim().toLowerCase(Locale.ROOT).replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        Page<User> users =
            role == null && !hasSearch
                ? userRepository.findAll(pageable)
                : userRepository.findAllByManagedRoleAndSearch(role == null ? "" : role.name(), searchPattern, pageable);
        return users.map(AdminUserDTO::new);
    }

    @Transactional(readOnly = true)
    public Optional<AdminUserDTO> getUser(String login) {
        return userRepository.findOneWithAuthoritiesByLogin(login).map(AdminUserDTO::new);
    }

    public AdminUserDTO setUserActivation(String login, boolean activated) {
        User user = userRepository
            .findOneWithAuthoritiesByLogin(login)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        if (hasAdminRole(user)) {
            throw new BadRequestAlertException("The admin account cannot be locked or activated", "userManagement", "adminAccessProtected");
        }
        userService.clearUserCaches(user);
        user.setActivated(activated);
        User savedUser = userRepository.save(user);
        userService.clearUserCaches(savedUser);
        return new AdminUserDTO(savedUser);
    }

    @Transactional(readOnly = true)
    public List<String> getManagedRoles() {
        return Arrays.stream(Role.values())
            .filter(role -> role != Role.ROLE_ADMIN)
            .map(Role::name)
            .toList();
    }

    @Transactional(readOnly = true)
    public Page<InstructorApplicationDTO> getInstructorApplications(InstructorApplicationStatus status, Pageable pageable) {
        if (
            status != InstructorApplicationStatus.PENDING &&
            status != InstructorApplicationStatus.ACTIVE &&
            status != InstructorApplicationStatus.REJECTED
        ) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported instructor application status");
        }
        return userProfileRepository
            .findInstructorApplications(AuthoritiesConstants.INSTRUCTOR, status, pageable)
            .map(InstructorApplicationDTO::from);
    }

    @Transactional(readOnly = true)
    public InstructorApplicationDTO getInstructorApplication(Long userId) {
        UserProfile profile = userProfileRepository
            .findOneByUserId(userId)
            .filter(this::isInstructorApplication)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Instructor application not found"));
        return InstructorApplicationDTO.from(profile);
    }

    public InstructorApplicationDTO approveInstructorApplication(Long userId) {
        return reviewInstructorApplication(userId, InstructorApplicationStatus.ACTIVE, null);
    }

    public InstructorApplicationDTO rejectInstructorApplication(Long userId, String reason) {
        if (reason == null || reason.isBlank() || reason.length() > 2000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Rejection reason must be between 1 and 2000 characters");
        }
        return reviewInstructorApplication(userId, InstructorApplicationStatus.REJECTED, reason.trim());
    }

    private InstructorApplicationDTO reviewInstructorApplication(Long userId, InstructorApplicationStatus decision, String reason) {
        UserProfile profile = userProfileRepository
            .findInstructorApplicationForUpdate(userId)
            .filter(this::isInstructorApplication)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Instructor application not found"));
        if (!profile.getUser().isActivated()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email verification is required before review");
        }
        if (profile.getInstructorStatus() != InstructorApplicationStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Instructor application has already been reviewed");
        }
        SecurityUtils.getCurrentUserLogin().orElseThrow(() -> new AccessDeniedException("Admin login required"));
        Instant now = Instant.now();
        profile.setInstructorStatus(decision);
        profile.setInstructorRejectionReason(reason);
        profile.setInstructorReviewedAt(now);
        profile.setUpdatedAt(now);
        return InstructorApplicationDTO.from(userProfileRepository.saveAndFlush(profile));
    }

    private boolean isInstructorApplication(UserProfile profile) {
        return (
            profile.getInstructorStatus() != null &&
            profile
                .getUser()
                .getAuthorities()
                .stream()
                .anyMatch(authority -> AuthoritiesConstants.INSTRUCTOR.equals(authority.getName()))
        );
    }

    private boolean hasAdminRole(User user) {
        return user
            .getAuthorities()
            .stream()
            .anyMatch(authority -> AuthoritiesConstants.ADMIN.equals(authority.getName()));
    }

    private Set<Authority> resolveManagedAuthorities(Set<String> requestedRoles) {
        Set<String> roles = requestedRoles == null ? Set.of() : requestedRoles;
        Set<String> allowedRoles = Set.of(
            AuthoritiesConstants.USER,
            Role.ROLE_ADMIN.name(),
            Role.ROLE_INSTRUCTOR.name(),
            Role.ROLE_STUDENT.name(),
            Role.ROLE_PARENT.name(),
            Role.ROLE_REVIEWER.name()
        );
        long selectedBusinessRoles = roles
            .stream()
            .filter(role -> !AuthoritiesConstants.USER.equals(role))
            .count();
        if (!allowedRoles.containsAll(roles) || selectedBusinessRoles > 1) {
            throw new BadRequestAlertException("Choose one valid role", "userManagement", "invalidRole");
        }

        // Existing clients submit ROLE_USER alone. Treat it as the student role.
        String businessRole = roles
            .stream()
            .filter(role -> !AuthoritiesConstants.USER.equals(role))
            .findFirst()
            .orElse(Role.ROLE_STUDENT.name());
        return Set.of(requireAuthority(AuthoritiesConstants.USER), requireAuthority(businessRole));
    }

    private Authority requireAuthority(String name) {
        return authorityRepository.findById(name).orElseThrow(() -> new IllegalStateException("Missing authority: " + name));
    }
}
