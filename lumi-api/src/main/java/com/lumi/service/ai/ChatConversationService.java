package com.lumi.service.ai;

import com.lumi.domain.AiConversation;
import com.lumi.domain.enumeration.AiConversationType;
import com.lumi.repository.AiConversationRepository;
import com.lumi.repository.UserRepository;
import com.lumi.security.SecurityUtils;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(
    name = "lumi.ai.chat.enabled",
    havingValue = "true"
)
public class ChatConversationService {

    private final AiConversationRepository conversationRepository;
    private final UserRepository userRepository;
    private final ChatContextService contexts;

    public record CreatedConversation(
        Long conversationId,
        Instant createdAt,
        Instant updatedAt
    ) {}

    @Transactional(readOnly = true)
    @PreAuthorize("isAuthenticated()")
    public java.util.Optional<CreatedConversation> latestForLesson(Long lessonId) {
        String login = SecurityUtils.getCurrentUserLogin()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Bạn cần đăng nhập."));
        if (lessonId == null || lessonId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bài học không hợp lệ.");
        }
        contexts.requireLesson(lessonId, login);
        return conversationRepository
            .findFirstByUser_LoginAndLesson_IdAndTypeOrderByCreatedAtDescIdDesc(login, lessonId, AiConversationType.RAG_TUTOR.name())
            .map(value -> new CreatedConversation(value.getId(), value.getCreatedAt(), value.getUpdatedAt()));
    }

    @Transactional
    @PreAuthorize("isAuthenticated()")
    public CreatedConversation create() { return create(null); }

    @Transactional
    @PreAuthorize("isAuthenticated()")
    public CreatedConversation create(Long lessonId) {
        String login = SecurityUtils.getCurrentUserLogin()
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "Bạn cần đăng nhập."
            ));

        var user = userRepository.findOneByLogin(login)
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "Không tìm thấy tài khoản."
            ));

        Instant now = Instant.now();

        AiConversation conversation = new AiConversation()
            .type(AiConversationType.RAG_TUTOR.name())
            .lesson(contexts.requireLesson(lessonId, login))
            .user(user)
            .createdAt(now)
            .updatedAt(now);

        conversation = conversationRepository.saveAndFlush(conversation);

        return new CreatedConversation(
            conversation.getId(),
            conversation.getCreatedAt(),
            conversation.getUpdatedAt()
        );
    }
}
