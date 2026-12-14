package com.lumi.service;

import com.lumi.domain.*;
import com.lumi.domain.enumeration.RecordStatus;
import com.lumi.repository.*;
import com.lumi.security.AuthoritiesConstants;
import com.lumi.security.SecurityUtils;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class ClassActivityService {

    private static final String LESSON_STATE_ROWS = """
    SELECT member.id AS member_id, activity.key::bigint AS material_id, state.*
    FROM class_members member
    CROSS JOIN LATERAL jsonb_each(member.lesson_activity) AS activity
    CROSS JOIN LATERAL jsonb_to_record(activity.value) AS state(
        pdf_page integer, video_second integer, pdf_completed boolean, video_completed boolean
    )
    """;

    private final JdbcTemplate jdbc;
    private final UserRepository users;
    private final StudyClassRepository classes;
    private final ClassMemberRepository members;
    private final ClassMaterialRepository materials;
    private final ParentStudentLinkRepository links;
    private final AssignmentStudentRepository recipients;
    private final AssignmentSubmissionRepository submissions;

    public ClassActivityService(
        JdbcTemplate jdbc,
        UserRepository users,
        StudyClassRepository classes,
        ClassMemberRepository members,
        ClassMaterialRepository materials,
        ParentStudentLinkRepository links,
        AssignmentStudentRepository recipients,
        AssignmentSubmissionRepository submissions
    ) {
        this.jdbc = jdbc;
        this.users = users;
        this.classes = classes;
        this.members = members;
        this.materials = materials;
        this.links = links;
        this.recipients = recipients;
        this.submissions = submissions;
    }

    public record LessonState(Long materialId, Integer pdfPage, Integer videoSecond, boolean pdfCompleted, boolean videoCompleted) {}

    public record SaveMedia(
        @NotNull @Pattern(regexp = "PDF|VIDEO") String media,
        @NotNull @Min(0) @Max(1000000) Integer position,
        boolean completed
    ) {}

    public record LessonCount(Long studentId, int completedLessons, int totalLessons) {}

    public record Announcement(Long id, String title, String content, Instant createdAt) {}

    public record CreateAnnouncement(@NotBlank @Size(max = 150) String title, @NotBlank @Size(max = 3000) String content) {}

    public record ChildClass(Long id, String name, String instructorName, String membershipStatus, String status) {}

    public record ChildLesson(Long id, String title, String fileType, boolean completed) {}

    public record ChildAssignment(Long id, String title, Instant dueAt, String status, BigDecimal score, String feedback) {}

    public record ChildClassView(
        ChildClass classroom,
        List<ChildLesson> lessons,
        List<ChildAssignment> assignments,
        List<Announcement> announcements,
        String instructorRemark
    ) {}

    @Transactional(readOnly = true)
    public List<LessonState> studentLessonStates(Long classId) {
        StudyClass classroom = classroom(classId);
        ClassMember member = member(classId, currentUser().getId());
        Set<Long> publishedIds = publishedMaterials(classroom.getId()).stream().map(ClassMaterial::getId).collect(Collectors.toSet());
        return states(member.getId())
            .values()
            .stream()
            .filter(state -> publishedIds.contains(state.materialId()))
            .toList();
    }

    public void saveMedia(Long classId, Long materialId, SaveMedia input) {
        requireActive(classroom(classId));
        ClassMember member = member(classId, currentUser().getId());
        ClassMaterial material = materials
            .findById(materialId)
            .filter(item -> Objects.equals(item.getStudyClass().getId(), classId) && "PUBLISHED".equals(item.getStatus()))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài học"));
        boolean pdf = "PDF".equals(input.media());
        if (!"BOTH".equals(material.getFileType()) && !input.media().equals(material.getFileType())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bài học không có nội dung này");
        }
        int position = pdf ? Math.max(1, input.position()) : input.position();
        String materialKey = materialId.toString();
        String positionKey = pdf ? "pdf_page" : "video_second";
        String completionKey = pdf ? "pdf_completed" : "video_completed";
        int updated = jdbc.update(
            """
            UPDATE class_members AS member
            SET lesson_activity = jsonb_set(
                member.lesson_activity,
                ARRAY[?::text],
                coalesce(member.lesson_activity -> ?::text, '{}'::jsonb) || jsonb_build_object(
                    ?::text, ?::integer,
                    ?::text, coalesce((member.lesson_activity -> ?::text ->> ?::text)::boolean, false) OR ?::boolean
                )
            )
            WHERE member.id = ? AND member.status = 'ACTIVE'
              AND EXISTS (SELECT 1 FROM classes WHERE id = member.study_class_id AND status = 'ACTIVE' AND is_deleted IS NOT TRUE)
              AND EXISTS (SELECT 1 FROM class_materials WHERE id = ? AND study_class_id = member.study_class_id AND status = 'PUBLISHED')
            """,
            materialKey,
            materialKey,
            positionKey,
            position,
            completionKey,
            materialKey,
            completionKey,
            input.completed(),
            member.getId(),
            materialId
        );
        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Bài học hoặc quyền truy cập lớp đã thay đổi");
        }
    }

    @Transactional(readOnly = true)
    public List<LessonCount> instructorLessonCounts(Long classId) {
        owned(classId);
        List<ClassMaterial> published = publishedMaterials(classId);
        Map<Long, Map<Long, LessonState>> statesByMember = new HashMap<>();
        jdbc.query(
            LESSON_STATE_ROWS + "WHERE member.study_class_id = ? AND member.status = 'ACTIVE'",
            rs -> {
                LessonState state = readState(rs);
                statesByMember.computeIfAbsent(rs.getLong("member_id"), id -> new HashMap<>()).put(state.materialId(), state);
            },
            classId
        );
        return members
            .findByStudyClassIdOrderByRequestedAtAsc(classId)
            .stream()
            .filter(m -> "ACTIVE".equals(m.getStatus()))
            .map(m -> {
                Map<Long, LessonState> progress = statesByMember.getOrDefault(m.getId(), Map.of());
                int completed = (int) published
                    .stream()
                    .filter(item -> completed(item, progress.get(item.getId())))
                    .count();
                return new LessonCount(m.getStudent().getId(), completed, published.size());
            })
            .toList();
    }

    @Transactional(readOnly = true)
    public List<Announcement> readAnnouncements(Long classId) {
        StudyClass classroom = classroom(classId);
        User user = currentUser();
        if (!Objects.equals(classroom.getInstructor().getId(), user.getId())) member(classId, user.getId());
        return announcements(classId);
    }

    public void publishAnnouncement(Long classId, CreateAnnouncement input) {
        StudyClass classroom = owned(classId);
        requireActive(classroom);
        int updated = jdbc.update(
            """
            UPDATE classes
            SET announcements = jsonb_build_array(jsonb_build_object(
                'id', coalesce((announcements -> 0 ->> 'id')::bigint, 0) + 1,
                'title', ?::text, 'content', ?::text, 'created_at', now()
            )) || announcements
            WHERE id = ? AND instructor_id = ? AND status = 'ACTIVE' AND is_deleted IS NOT TRUE
            """,
            input.title().trim(),
            input.content().trim(),
            classId,
            classroom.getInstructor().getId()
        );
        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Lớp không còn mở đăng thông báo");
        }
    }

    @Transactional(readOnly = true)
    public List<ChildClass> childClasses(Long studentId) {
        requireLinkedStudent(studentId);
        return members
            .findByStudentIdOrderByRequestedAtDesc(studentId)
            .stream()
            .filter(item -> !"REMOVED".equals(item.getStatus()) && !Boolean.TRUE.equals(item.getStudyClass().getIsDeleted()))
            .map(this::childClass)
            .toList();
    }

    @Transactional(readOnly = true)
    public ChildClassView childClass(Long studentId, Long classId) {
        requireLinkedStudent(studentId);
        classroom(classId);
        ClassMember member = member(classId, studentId);
        Map<Long, LessonState> progress = states(member.getId());
        List<ChildLesson> lessons = publishedMaterials(classId)
            .stream()
            .map(item -> new ChildLesson(item.getId(), item.getTitle(), item.getFileType(), completed(item, progress.get(item.getId()))))
            .toList();
        Map<Long, AssignmentSubmission> submitted = submissions
            .findByAssignmentStudyClassId(classId)
            .stream()
            .filter(item -> Objects.equals(item.getStudent().getId(), studentId))
            .collect(
                Collectors.toMap(item -> item.getAssignment().getId(), Function.identity(), (left, right) ->
                    left.getId() > right.getId() ? left : right
                )
            );
        List<ChildAssignment> tasks = recipients
            .findByAssignmentStudyClassId(classId)
            .stream()
            .filter(item -> Objects.equals(item.getStudent().getId(), studentId))
            .map(AssignmentStudent::getAssignment)
            .filter(
                item ->
                    !Boolean.TRUE.equals(item.getIsDeleted()) &&
                    "PUBLISHED".equals(item.getStatus()) &&
                    !ClassroomService.isParentAssignedAssignment(item)
            )
            .distinct()
            .map(item -> {
                AssignmentSubmission submission = submitted.get(item.getId());
                return new ChildAssignment(
                    item.getId(),
                    item.getTitle(),
                    item.getDueAt(),
                    submission == null ? "NOT_SUBMITTED" : submission.getStatus(),
                    submission == null ? null : submission.getScore(),
                    submission == null ? null : submission.getTeacherFeedback()
                );
            })
            .toList();
        return new ChildClassView(childClass(member), lessons, tasks, announcements(classId), member.getInstructorRemark());
    }

    private ChildClass childClass(ClassMember member) {
        StudyClass classroom = member.getStudyClass();
        User instructor = classroom.getInstructor();
        String name = (
            (instructor.getLastName() == null ? "" : instructor.getLastName()) +
            " " +
            (instructor.getFirstName() == null ? "" : instructor.getFirstName())
        ).trim();
        return new ChildClass(
            classroom.getId(),
            classroom.getName(),
            name.isBlank() ? instructor.getLogin() : name,
            member.getStatus(),
            classroom.getStatus() == null ? null : classroom.getStatus().name()
        );
    }

    private List<ClassMaterial> publishedMaterials(Long classId) {
        return materials
            .findByStudyClassIdOrderByOrderIndexAscIdAsc(classId)
            .stream()
            .filter(item -> "PUBLISHED".equals(item.getStatus()))
            .toList();
    }

    private Map<Long, LessonState> states(Long memberId) {
        return jdbc
            .query(LESSON_STATE_ROWS + "WHERE member.id = ?", (rs, row) -> readState(rs), memberId)
            .stream()
            .collect(Collectors.toMap(LessonState::materialId, Function.identity()));
    }

    private LessonState readState(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new LessonState(
            rs.getLong("material_id"),
            rs.getObject("pdf_page", Integer.class),
            rs.getObject("video_second", Integer.class),
            rs.getBoolean("pdf_completed"),
            rs.getBoolean("video_completed")
        );
    }

    private boolean completed(ClassMaterial material, LessonState state) {
        if (state == null) return false;
        return switch (material.getFileType()) {
            case "PDF" -> state.pdfCompleted();
            case "VIDEO" -> state.videoCompleted();
            case "BOTH" -> state.pdfCompleted() && state.videoCompleted();
            default -> false;
        };
    }

    private List<Announcement> announcements(Long classId) {
        return jdbc.query(
            """
            SELECT (item.value ->> 'id')::bigint AS id, item.value ->> 'title' AS title,
                item.value ->> 'content' AS content, (item.value ->> 'created_at')::timestamptz AS created_at
            FROM classes CROSS JOIN LATERAL jsonb_array_elements(announcements) WITH ORDINALITY AS item(value, position)
            WHERE classes.id = ? ORDER BY item.position LIMIT 50
            """,
            (rs, row) ->
                new Announcement(
                    rs.getLong("id"),
                    rs.getString("title"),
                    rs.getString("content"),
                    rs.getTimestamp("created_at").toInstant()
                ),
            classId
        );
    }

    private User currentUser() {
        return users
            .findOneByLogin(SecurityUtils.getCurrentUserLogin().orElse(""))
            .filter(User::isActivated)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    private StudyClass classroom(Long classId) {
        return classes
            .findById(classId)
            .filter(item -> !Boolean.TRUE.equals(item.getIsDeleted()))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lớp"));
    }

    private StudyClass owned(Long classId) {
        StudyClass classroom = classroom(classId);
        if (!Objects.equals(classroom.getInstructor().getId(), currentUser().getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không quản lý lớp này");
        }
        return classroom;
    }

    private ClassMember member(Long classId, Long studentId) {
        return members
            .findByStudyClassIdAndStudentId(classId, studentId)
            .filter(item -> "ACTIVE".equals(item.getStatus()))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Học sinh chưa là thành viên của lớp"));
    }

    private void requireActive(StudyClass classroom) {
        if (classroom.getStatus() != RecordStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Lớp không còn mở hoạt động mới");
        }
    }

    private void requireLinkedStudent(Long studentId) {
        User parent = currentUser();
        boolean linked = links
            .findByParentIdWithStudent(parent.getId())
            .stream()
            .filter(link -> "LINKED".equals(link.getStatus()) && link.getRevokedAt() == null)
            .map(ParentStudentLink::getStudent)
            .anyMatch(
                student ->
                    student != null &&
                    student.isActivated() &&
                    student.getId().equals(studentId) &&
                    student
                        .getAuthorities()
                        .stream()
                        .anyMatch(role -> AuthoritiesConstants.STUDENT.equals(role.getName()))
            );
        if (!linked) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Học sinh chưa được liên kết với phụ huynh này");
    }
}
