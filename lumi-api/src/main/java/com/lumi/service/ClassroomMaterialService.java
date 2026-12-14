package com.lumi.service;

import com.lumi.domain.ClassMaterial;
import com.lumi.domain.StudyClass;
import com.lumi.domain.User;
import com.lumi.domain.enumeration.ClassMemberStatus;
import com.lumi.repository.ClassMaterialRepository;
import com.lumi.repository.ClassMemberRepository;
import com.lumi.repository.StudyClassRepository;
import com.lumi.repository.UserRepository;
import com.lumi.security.SecurityUtils;
import com.lumi.service.dto.studyClass.ClassroomDTO;
import com.lumi.service.storage.ClassroomObjectStorage;
import com.lumi.service.storage.ClassroomStorageCleanup;
import com.lumi.service.storage.CourseFileValidator;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class ClassroomMaterialService {

    private final StudyClassRepository classes;
    private final ClassMemberRepository members;
    private final ClassMaterialRepository materials;
    private final UserRepository users;
    private final CourseFileValidator validator;
    private final ClassroomObjectStorage storage;
    private final ClassroomStorageCleanup cleanup;
    private final Path uploadRoot;

    public ClassroomMaterialService(
        StudyClassRepository classes,
        ClassMemberRepository members,
        ClassMaterialRepository materials,
        UserRepository users,
        CourseFileValidator validator,
        ClassroomObjectStorage storage,
        ClassroomStorageCleanup cleanup,
        @Value("${lumi.classroom-upload-dir:uploads/classrooms}") String uploadRoot
    ) {
        this.classes = classes;
        this.members = members;
        this.materials = materials;
        this.users = users;
        this.validator = validator;
        this.storage = storage;
        this.cleanup = cleanup;
        this.uploadRoot = Path.of(uploadRoot).toAbsolutePath().normalize();
    }

    public ClassroomDTO.Material upload(Long classId, String title, MultipartFile file) {
        String name = file == null ? "" : file.getOriginalFilename();
        boolean isPdf = name != null && name.toLowerCase(java.util.Locale.ROOT).endsWith(".pdf");
        return upload(classId, title, null, isPdf ? file : null, isPdf ? null : file);
    }

    public ClassroomDTO.Material upload(Long classId, String title, String description, MultipartFile pdfFile, MultipartFile videoFile) {
        StudyClass studyClass = requireOwnedClass(classId);
        if (title == null || title.isBlank() || title.trim().length() > 255) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tên bài học phải có từ 1 đến 255 ký tự");
        }
        boolean hasPdf = pdfFile != null && !pdfFile.isEmpty();
        boolean hasVideo = videoFile != null && !videoFile.isEmpty();
        if (!hasPdf && !hasVideo) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng chọn ít nhất một tệp PDF hoặc Video MP4");
        }
        int nextIndex =
            materials
                .findByStudyClassIdOrderByOrderIndexAscIdAsc(classId)
                .stream()
                .filter(item -> !"DELETED".equals(item.getStatus()))
                .map(ClassMaterial::getOrderIndex)
                .filter(Objects::nonNull)
                .mapToInt(Integer::intValue)
                .max()
                .orElse(-1) + 1;
        Instant now = Instant.now();
        ClassMaterial material = new ClassMaterial()
            .studyClass(studyClass)
            .title(title.trim())
            .description(description == null || description.isBlank() ? null : description.trim())
            .orderIndex(nextIndex)
            .status("PUBLISHED")
            .uploadedAt(now)
            .updatedAt(now);
        applyMediaUploads(classId, material, pdfFile, videoFile);
        material = materials.saveAndFlush(material);
        return toDto(classId, material);
    }

    public ClassroomDTO.Material update(
        Long classId,
        Long materialId,
        String title,
        String description,
        MultipartFile pdfFile,
        MultipartFile videoFile,
        boolean removePdf,
        boolean removeVideo
    ) {
        requireOwnedClass(classId);
        ClassMaterial material = materials
            .findById(materialId)
            .filter(item -> Objects.equals(item.getStudyClass().getId(), classId) && !"DELETED".equals(item.getStatus()))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài học"));
        if (title == null || title.isBlank() || title.trim().length() > 255) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tên bài học phải có từ 1 đến 255 ký tự");
        }
        material.setTitle(title.trim());
        material.setDescription(description == null || description.isBlank() ? null : description.trim());
        material.setUpdatedAt(Instant.now());

        if (removePdf && ("BOTH".equals(material.getFileType()) || (videoFile != null && !videoFile.isEmpty()))) {
            if ("BOTH".equals(material.getFileType()) && material.getVideoUrl() != null) {
                material.setFileUrl(material.getVideoUrl());
                material.setFileObjectKey(material.getVideoObjectKey());
                material.setFileSizeBytes(material.getVideoSizeBytes() != null ? material.getVideoSizeBytes() : 0L);
                material.setFileType("VIDEO");
            }
        }
        if (removeVideo && ("BOTH".equals(material.getFileType()) || (pdfFile != null && !pdfFile.isEmpty()))) {
            material.setVideoUrl(null);
            material.setVideoObjectKey(null);
            material.setVideoSizeBytes(null);
            if ("BOTH".equals(material.getFileType())) {
                material.setFileType("PDF");
            }
        }
        applyMediaUploads(classId, material, pdfFile, videoFile);
        material = materials.saveAndFlush(material);
        return toDto(classId, material);
    }

    public void delete(Long classId, Long materialId) {
        requireOwnedClass(classId);
        ClassMaterial material = materials
            .findById(materialId)
            .filter(item -> Objects.equals(item.getStudyClass().getId(), classId) && !"DELETED".equals(item.getStatus()))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài học"));
        material.setStatus("DELETED");
        material.setUpdatedAt(Instant.now());
        materials.saveAndFlush(material);
    }

    private StudyClass requireOwnedClass(Long classId) {
        User instructor = users
            .findOneByLogin(SecurityUtils.getCurrentUserLogin().orElse(""))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        StudyClass studyClass = classes
            .findById(classId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lớp"));
        if (Boolean.TRUE.equals(studyClass.getIsDeleted()) || !Objects.equals(studyClass.getInstructor().getId(), instructor.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không quản lý lớp này");
        }
        return studyClass;
    }

    private void applyMediaUploads(Long classId, ClassMaterial material, MultipartFile pdfFile, MultipartFile videoFile) {
        boolean uploadPdf = pdfFile != null && !pdfFile.isEmpty();
        boolean uploadVideo = videoFile != null && !videoFile.isEmpty();
        if (uploadPdf) {
            String pdfName = pdfFile.getOriginalFilename();
            if (pdfName == null || !pdfName.toLowerCase(java.util.Locale.ROOT).endsWith(".pdf")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tệp tài liệu phải có định dạng PDF");
            }
            try (var validated = validator.validate(pdfFile, CourseFileValidator.Kind.DOCUMENT)) {
                if (pdfFile.getSize() > 25 * 1024 * 1024L) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tệp PDF vượt quá 25 MB");
                }
                var stored = storeMedia(
                    classId,
                    CourseFileValidator.Kind.DOCUMENT,
                    validated.path(),
                    validated.name(),
                    validated.mimeType()
                );
                if ("VIDEO".equals(material.getFileType()) && material.getVideoUrl() == null && !uploadVideo) {
                    material.setVideoUrl(material.getFileUrl());
                    material.setVideoObjectKey(material.getFileObjectKey());
                    material.setVideoSizeBytes(material.getFileSizeBytes());
                }
                material.setFileUrl(stored.url());
                material.setFileObjectKey(stored.objectKey());
                material.setFileSizeBytes(stored.size());
                material.setFileType(
                    uploadVideo ||
                        "VIDEO".equals(material.getFileType()) ||
                        "BOTH".equals(material.getFileType()) ||
                        material.getVideoUrl() != null
                        ? "BOTH"
                        : "PDF"
                );
            } catch (IOException error) {
                throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Không lưu được tệp PDF");
            }
        }
        if (uploadVideo) {
            String videoName = videoFile.getOriginalFilename();
            if (videoName == null || !videoName.toLowerCase(java.util.Locale.ROOT).endsWith(".mp4")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tệp video phải có định dạng MP4");
            }
            try (var validated = validator.validate(videoFile, CourseFileValidator.Kind.VIDEO)) {
                if (videoFile.getSize() > 500 * 1024 * 1024L) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tệp video vượt quá 500 MB");
                }
                var stored = storeMedia(classId, CourseFileValidator.Kind.VIDEO, validated.path(), validated.name(), validated.mimeType());
                material.setVideoUrl(stored.url());
                material.setVideoObjectKey(stored.objectKey());
                material.setVideoSizeBytes(stored.size());
                if ("PDF".equals(material.getFileType()) || "BOTH".equals(material.getFileType()) || uploadPdf) {
                    material.setFileType("BOTH");
                } else {
                    material.setFileUrl(stored.url());
                    material.setFileObjectKey(stored.objectKey());
                    material.setFileSizeBytes(stored.size());
                    material.setFileType("VIDEO");
                }
            } catch (IOException error) {
                throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Không lưu được tệp video");
            }
        }
    }

    private record StoredMedia(String url, String objectKey, long size) {}

    private StoredMedia storeMedia(Long classId, CourseFileValidator.Kind kind, Path source, String name, String mimeType)
        throws IOException {
        try {
            var uploaded = storage.upload(classId, kind, source, name, mimeType);
            cleanup.onRollback(classId, uploaded.url());
            return new StoredMedia(uploaded.url(), null, uploaded.size());
        } catch (ResponseStatusException unavailable) {
            if (unavailable.getStatusCode() != HttpStatus.SERVICE_UNAVAILABLE) {
                throw unavailable;
            }
            Files.createDirectories(uploadRoot);
            String ext = kind == CourseFileValidator.Kind.DOCUMENT ? ".pdf" : ".mp4";
            String key = java.util.UUID.randomUUID() + ext;
            Path target = uploadRoot.resolve(key).normalize();
            Files.copy(source, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            long size = Files.size(target);
            return new StoredMedia("/api/classes/" + classId + "/materials/local/" + key, key, size);
        }
    }

    private ClassroomDTO.Material toDto(Long classId, ClassMaterial material) {
        boolean hasVideo =
            "VIDEO".equals(material.getFileType()) || "BOTH".equals(material.getFileType()) || material.getVideoUrl() != null;
        return new ClassroomDTO.Material(
            material.getId(),
            material.getTitle(),
            material.getFileType(),
            publicUrl(classId, material.getId()),
            material.getUploadedAt(),
            material.getOrderIndex(),
            material.getDescription(),
            hasVideo ? publicUrl(classId, material.getId()) + "?media=VIDEO" : null,
            material.getAiSummary()
        );
    }

    public String summarizePdf(Long classId, Long materialId, com.lumi.service.ai.LessonSummaryService summaryService) {
        ClassMaterial material = authorizedMaterial(classId, materialId);
        if (!"PDF".equals(material.getFileType()) && !"BOTH".equals(material.getFileType())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bài học này không có tệp PDF để tóm tắt");
        }
        byte[] pdfBytes = readPdfBytes(classId, material);
        if (pdfBytes == null || pdfBytes.length == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không đọc được nội dung tệp PDF");
        }
        var response = summaryService.summarizeFile(pdfBytes, material.getTitle() + ".pdf", material.getTitle(), false, false);
        String summary = response == null ? null : response.summary();
        if (summary == null || summary.isBlank()) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Không tạo được bản tóm tắt AI");
        }
        String login = SecurityUtils.getCurrentUserLogin().orElse("");
        if (material.getStudyClass().getInstructor().getLogin().equals(login)) {
            material.setAiSummary(summary.trim());
            material.setUpdatedAt(Instant.now());
            materials.saveAndFlush(material);
        }
        return summary.trim();
    }

    private byte[] readPdfBytes(Long classId, ClassMaterial material) {
        String key = material.getFileObjectKey();
        if (key != null && key.matches("[a-f0-9-]{36}\\.pdf")) {
            Path path = uploadRoot.resolve(key).normalize();
            if (!path.startsWith(uploadRoot) || !Files.isRegularFile(path)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Tệp PDF không tồn tại");
            }
            try {
                return Files.readAllBytes(path);
            } catch (IOException error) {
                throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Không đọc được tệp PDF");
            }
        }
        var access = storage.access(classId, material.getFileUrl(), material.getTitle() + ".pdf");
        return org.springframework.web.client.RestClient.create()
            .get()
            .uri(java.net.URI.create(access.url()))
            .retrieve()
            .body(byte[].class);
    }

    public List<ClassroomDTO.Material> reorder(Long classId, List<Long> materialIds) {
        User instructor = users
            .findOneByLogin(SecurityUtils.getCurrentUserLogin().orElse(""))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        StudyClass studyClass = classes
            .findById(classId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lớp"));
        if (Boolean.TRUE.equals(studyClass.getIsDeleted()) || !Objects.equals(studyClass.getInstructor().getId(), instructor.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không quản lý lớp này");
        }
        List<ClassMaterial> current = materials
            .findByStudyClassIdOrderByOrderIndexAscIdAsc(classId)
            .stream()
            .filter(item -> !"DELETED".equals(item.getStatus()))
            .toList();
        if (
            materialIds == null ||
            materialIds.stream().anyMatch(Objects::isNull) ||
            materialIds.size() != current.size() ||
            Set.copyOf(materialIds).size() != current.size() ||
            !current.stream().map(ClassMaterial::getId).collect(java.util.stream.Collectors.toSet()).equals(Set.copyOf(materialIds))
        ) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Danh sách sắp xếp bài học không hợp lệ");
        }
        for (int index = 0; index < materialIds.size(); index++) {
            Long materialId = materialIds.get(index);
            int order = index;
            current
                .stream()
                .filter(item -> item.getId().equals(materialId))
                .findFirst()
                .orElseThrow()
                .setOrderIndex(order);
        }
        materials.saveAll(current);
        return current
            .stream()
            .sorted(java.util.Comparator.comparing(ClassMaterial::getOrderIndex))
            .map(item -> toDto(classId, item))
            .toList();
    }

    @Transactional(readOnly = true)
    public FileAccess access(Long classId, Long materialId) {
        return access(classId, materialId, null);
    }

    @Transactional(readOnly = true)
    public FileAccess access(Long classId, Long materialId, String media) {
        ClassMaterial material = authorizedMaterial(classId, materialId);
        boolean requestVideo =
            "VIDEO".equalsIgnoreCase(media) && (material.getVideoUrl() != null || "VIDEO".equals(material.getFileType()));
        String key = requestVideo && material.getVideoObjectKey() != null ? material.getVideoObjectKey() : material.getFileObjectKey();
        if (key == null || !key.matches("[a-f0-9-]{36}\\.(pdf|mp4)")) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Tệp cũ không tồn tại");
        }
        Path path = uploadRoot.resolve(key).normalize();
        if (!path.startsWith(uploadRoot) || !Files.isRegularFile(path)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Tệp bài học không tồn tại");
        }
        try {
            Resource resource = new UrlResource(path.toUri());
            String mimeType = requestVideo || "VIDEO".equals(material.getFileType()) ? "video/mp4" : "application/pdf";
            return new FileAccess(resource, mimeType);
        } catch (java.net.MalformedURLException error) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Không đọc được tệp bài học");
        }
    }

    @Transactional(readOnly = true)
    public ClassroomObjectStorage.Access accessUrl(Long classId, Long materialId) {
        return accessUrl(classId, materialId, null);
    }

    @Transactional(readOnly = true)
    public ClassroomObjectStorage.Access accessUrl(Long classId, Long materialId, String media) {
        ClassMaterial material = authorizedMaterial(classId, materialId);
        boolean requestVideo =
            "VIDEO".equalsIgnoreCase(media) && (material.getVideoUrl() != null || "VIDEO".equals(material.getFileType()));
        String key = requestVideo && material.getVideoObjectKey() != null ? material.getVideoObjectKey() : material.getFileObjectKey();
        if (key != null && key.matches("[a-f0-9-]{36}\\.(pdf|mp4)")) {
            return new ClassroomObjectStorage.Access(
                publicUrl(classId, materialId) + (requestVideo ? "?media=VIDEO" : ""),
                Instant.now().plusSeconds(300)
            );
        }
        String targetUrl = requestVideo && material.getVideoUrl() != null ? material.getVideoUrl() : material.getFileUrl();
        String ext = requestVideo || "VIDEO".equals(material.getFileType()) ? ".mp4" : ".pdf";
        return storage.access(classId, targetUrl, material.getTitle() + ext);
    }

    private String publicUrl(Long classId, Long materialId) {
        return "/api/classes/" + classId + "/materials/" + materialId + "/file";
    }

    private ClassMaterial authorizedMaterial(Long classId, Long materialId) {
        User user = users
            .findOneByLogin(SecurityUtils.getCurrentUserLogin().orElse(""))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        StudyClass studyClass = classes
            .findById(classId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lớp"));
        ClassMaterial material = materials
            .findById(materialId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài học"));
        if (
            Boolean.TRUE.equals(studyClass.getIsDeleted()) ||
            !Objects.equals(material.getStudyClass().getId(), classId) ||
            "DELETED".equals(material.getStatus())
        ) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài học");
        }
        boolean owner = Objects.equals(studyClass.getInstructor().getId(), user.getId());
        boolean enrolled = members
            .findByStudyClassIdAndStudentId(classId, user.getId())
            .filter(member -> ClassMemberStatus.ACTIVE.name().equals(member.getStatus()))
            .isPresent();
        if (!owner && (!enrolled || !"PUBLISHED".equals(material.getStatus()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không được xem bài học này");
        }
        return material;
    }

    public record FileAccess(Resource resource, String mimeType) {}
}
