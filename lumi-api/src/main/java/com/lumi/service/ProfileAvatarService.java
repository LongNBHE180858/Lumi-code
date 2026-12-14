package com.lumi.service;

import com.lumi.domain.User;
import com.lumi.repository.UserRepository;
import com.lumi.security.SecurityUtils;
import com.lumi.service.storage.CourseFileValidator;
import com.lumi.service.storage.CourseObjectStorage;
import com.lumi.service.storage.CourseStorageCleanup;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ProfileAvatarService {

    private final UserRepository users;
    private final CourseFileValidator validator;
    private final CourseObjectStorage storage;
    private final CourseStorageCleanup cleanup;

    public ProfileAvatarService(UserRepository users, CourseFileValidator validator, CourseObjectStorage storage, CourseStorageCleanup cleanup) {
        this.users = users;
        this.validator = validator;
        this.storage = storage;
        this.cleanup = cleanup;
    }

    public record Avatar(String imageUrl) {}

    @Transactional
    public Avatar updateOwnAvatar(MultipartFile file) {
        Long userId = SecurityUtils.getCurrentUserId().orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        try (var validated = validator.validateAvatar(file)) {
            User user = users.findForAvatarUpdate(userId).filter(User::isActivated).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.FORBIDDEN, "Không thể cập nhật ảnh của tài khoản này.")
            );
            String previous = user.getImageUrl();
            var uploaded = storage.uploadAvatar(userId, validated.path());
            cleanup.onRollback(uploaded.url());
            String playbackUrl = storage.access(uploaded.url(), "avatar.png", false).url();
            user.setImageUrl(uploaded.url());
            if (storage.isAvatarReference(userId, previous)) cleanup.afterCommit(previous);
            return new Avatar(playbackUrl);
        } catch (IOException failure) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Không thể xử lý ảnh đại diện.", failure);
        }
    }

    /** Call after authorizing the profile being displayed. */
    public String displayUrl(User user) {
        String reference = user.getImageUrl();
        if (!storage.isAvatarReference(user.getId(), reference)) return reference;
        try {
            return storage.access(reference, "avatar.png", false).url();
        } catch (ResponseStatusException unavailable) {
            return null;
        }
    }
}
