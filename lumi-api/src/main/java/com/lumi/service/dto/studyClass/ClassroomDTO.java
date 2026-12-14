package com.lumi.service.dto.studyClass;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record ClassroomDTO(
    Long id,
    String name,
    String description,
    String joinCode,
    List<Member> students,
    List<Material> lessons,
    List<Task> assignments,
    String instructorRemark,
    Instant remarkUpdatedAt
) {
    public ClassroomDTO(
        Long id,
        String name,
        String description,
        String joinCode,
        List<Member> students,
        List<Material> lessons,
        List<Task> assignments
    ) {
        this(id, name, description, joinCode, students, lessons, assignments, null, null);
    }

    public record Member(Long id, Long studentId, String name, String email, String status, Instant joinedAt) {}

    public record Material(
        Long id,
        String title,
        String fileType,
        String fileUrl,
        Instant uploadedAt,
        Integer orderIndex,
        String description,
        String videoUrl,
        String aiSummary
    ) {
        public Material(Long id, String title, String fileType, String fileUrl, Instant uploadedAt, Integer orderIndex) {
            this(id, title, fileType, fileUrl, uploadedAt, orderIndex, null, null, null);
        }

        public Material(
            Long id,
            String title,
            String fileType,
            String fileUrl,
            Instant uploadedAt,
            Integer orderIndex,
            String description,
            String videoUrl
        ) {
            this(id, title, fileType, fileUrl, uploadedAt, orderIndex, description, videoUrl, null);
        }
    }

    public record Task(
        Long id,
        String title,
        String instructions,
        Instant dueAt,
        String status,
        String fileName,
        String fileType,
        Long fileSizeBytes,
        Long examId,
        boolean assignedByParent,
        String examStatus,
        BigDecimal examScore,
        Long latestAttemptId
    ) {
        public Task(
            Long id,
            String title,
            String instructions,
            Instant dueAt,
            String status,
            String fileName,
            String fileType,
            Long fileSizeBytes
        ) {
            this(id, title, instructions, dueAt, status, fileName, fileType, fileSizeBytes, null, false, null, null, null);
        }
    }

    public record JoinedClass(Long id, String name, String description, String membershipStatus) {}

    public record MemberPage(List<Member> items, int page, long totalElements, int totalPages, long activeCount, long pendingCount) {}

    public record JoinedClassPage(List<JoinedClass> items, int page, long totalElements, int totalPages) {}

    public record JoinRequest(@NotBlank @Size(max = 10) String code) {}

    public record CreateTaskRequest(@NotBlank @Size(max = 255) String title, @Size(max = 5000) String instructions, Instant dueAt) {}
}
