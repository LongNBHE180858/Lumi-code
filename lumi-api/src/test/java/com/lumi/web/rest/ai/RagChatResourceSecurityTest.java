package com.lumi.web.rest.ai;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.lumi.service.ai.ChatConversationService;
import com.lumi.service.ai.ChatMessageService;
import com.lumi.service.ai.RagChatService;
import com.lumi.service.dto.ai.ChatRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

@SpringJUnitConfig(RagChatResourceSecurityTest.Config.class)
class RagChatResourceSecurityTest {

    @Configuration
    @EnableMethodSecurity
    static class Config {

        @Bean
        RagChatResource ragChatResource() {
            return new RagChatResource(mock(RagChatService.class), mock(ChatConversationService.class), mock(ChatMessageService.class));
        }
    }

    @Autowired
    RagChatResource resource;

    private final ChatRequest question = new ChatRequest("Phương trình bậc nhất hai ẩn là gì?");

    @Test
    @WithMockUser(username = "student01", authorities = "ROLE_STUDENT")
    void studentCanUseConversations() {
        assertThatCode(() -> resource.createConversation(null)).doesNotThrowAnyException();
        assertThatCode(() -> resource.sendMessage(1L, question)).doesNotThrowAnyException();
        assertThatCode(() -> resource.getMessages(1L)).doesNotThrowAnyException();
        assertThatCode(() -> resource.latestConversation(12L)).doesNotThrowAnyException();
    }

    @Test
    @WithMockUser(username = "student01", authorities = "ROLE_STUDENT")
    void studentCannotUseStatelessChat() {
        assertThatThrownBy(() -> resource.chat(question)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @WithMockUser(username = "admin", authorities = "ROLE_ADMIN")
    void adminCanUseStatelessChatButNotConversations() {
        assertThatCode(() -> resource.chat(question)).doesNotThrowAnyException();
        assertThatThrownBy(() -> resource.createConversation(null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> resource.sendMessage(1L, question)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> resource.getMessages(1L)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> resource.latestConversation(12L)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @WithMockUser(username = "parent01", authorities = "ROLE_PARENT")
    void parentCannotUseChatbot() {
        assertThatThrownBy(() -> resource.latestConversation(12L)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> resource.createConversation(null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> resource.sendMessage(1L, question)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> resource.chat(question)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void anonymousCannotUseChatbot() {
        assertThatThrownBy(() -> resource.latestConversation(12L)).isInstanceOf(AuthenticationCredentialsNotFoundException.class);
        assertThatThrownBy(() -> resource.createConversation(null)).isInstanceOf(AuthenticationCredentialsNotFoundException.class);
        assertThatThrownBy(() -> resource.sendMessage(1L, question)).isInstanceOf(AuthenticationCredentialsNotFoundException.class);
        assertThatThrownBy(() -> resource.getMessages(1L)).isInstanceOf(AuthenticationCredentialsNotFoundException.class);
        assertThatThrownBy(() -> resource.chat(question)).isInstanceOf(AuthenticationCredentialsNotFoundException.class);
    }
}
