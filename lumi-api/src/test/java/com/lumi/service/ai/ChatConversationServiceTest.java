package com.lumi.service.ai;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.lumi.domain.AiConversation;
import com.lumi.domain.Lesson;
import com.lumi.repository.AiConversationRepository;
import com.lumi.repository.AiMessageRepository;
import com.lumi.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.PlatformTransactionManager;

class ChatConversationServiceTest {
    private final AiConversationRepository repository = mock(AiConversationRepository.class);
    private final ChatContextService contexts = mock(ChatContextService.class);
    private final ChatConversationService service = new ChatConversationService(repository, mock(UserRepository.class), contexts);

    @BeforeEach
    void login() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("student01", "ignored"));
    }

    @AfterEach
    void clear() { SecurityContextHolder.clearContext(); }

    @Test
    void restoresOnlyCurrentUsersLessonConversation() {
        when(repository.findFirstByUser_LoginAndLesson_IdAndTypeOrderByCreatedAtDescIdDesc("student01", 12L, "RAG_TUTOR"))
            .thenReturn(Optional.of(new AiConversation().id(99L)));
        assertThat(service.latestForLesson(12L)).get().extracting(ChatConversationService.CreatedConversation::conversationId).isEqualTo(99L);
        verify(contexts).requireLesson(12L, "student01");
    }

    @Test
    void emptyLessonDoesNotCreateConversation() {
        assertThat(service.latestForLesson(12L)).isEmpty();
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void revokedAccessCannotLookUpConversation() {
        when(contexts.requireLesson(12L, "student01")).thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND));
        assertThatThrownBy(() -> service.latestForLesson(12L)).isInstanceOf(ResponseStatusException.class);
        verifyNoInteractions(repository);
    }

    @Test
    void invalidLessonAndAnonymousAreRejected() {
        assertThatThrownBy(() -> service.latestForLesson(0L)).isInstanceOf(ResponseStatusException.class);
        SecurityContextHolder.clearContext();
        assertThatThrownBy(() -> service.latestForLesson(12L)).isInstanceOf(ResponseStatusException.class);
        verifyNoInteractions(repository);
    }

    @Test
    void historyRejectsRevokedLessonAccessBeforeReadingMessages() {
        var messages = mock(AiMessageRepository.class);
        var historyService = new ChatMessageService(repository, messages, mock(RagChatService.class), mock(PlatformTransactionManager.class), contexts);
        when(repository.findByIdAndUser_Login(99L, "student01"))
            .thenReturn(Optional.of(new AiConversation().id(99L).type("RAG_TUTOR").lesson(new Lesson().id(12L))));
        when(contexts.requireLesson(12L, "student01")).thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND));
        assertThatThrownBy(() -> historyService.history(99L)).isInstanceOf(ResponseStatusException.class);
        verifyNoInteractions(messages);
    }

    @Test
    void historyRejectsAnotherUsersConversation() {
        var messages = mock(AiMessageRepository.class);
        var historyService = new ChatMessageService(repository, messages, mock(RagChatService.class), mock(PlatformTransactionManager.class), contexts);
        assertThatThrownBy(() -> historyService.history(99L)).isInstanceOf(ResponseStatusException.class);
        verifyNoInteractions(messages, contexts);
    }
}
