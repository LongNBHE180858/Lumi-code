package com.lumi.service.storage;

import java.nio.file.Path;
import java.time.Instant;

public interface CourseObjectStorage {
    record Uploaded(String url, String fileName, String mimeType, long size) {}

    record Access(String url, Instant expiresAt) {}

    Uploaded upload(Long courseId, CourseFileValidator.Kind kind, Path file, String name, String mimeType);
    Uploaded uploadAvatar(Long userId, Path file);
    Uploaded uploadParentQuestionImage(Long userId, Path file, String name, String mimeType);
    boolean isParentQuestionImageReference(String url);
    boolean isAvatarReference(Long userId, String url);
    boolean isCourseMediaReference(Long courseId, CourseFileValidator.Kind kind, String url);
    Access access(String url, String fileName, boolean download);
    Access access(String url, String fileName, boolean download, Instant accessExpiresAt);
    void delete(String url);
}
