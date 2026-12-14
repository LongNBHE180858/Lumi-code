package com.lumi.service.dto.ai;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ChatRequestTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    @Test
    void questionAtCharacterLimitIsValid() {
        var request = new ChatRequest("a".repeat(ChatRequest.MAX_QUESTION_CHARACTERS));

        assertThat(validator.validate(request)).isEmpty();
    }

    @Test
    void questionOverCharacterLimitIsRejectedEvenWithoutSpaces() {
        var request = new ChatRequest("a".repeat(ChatRequest.MAX_QUESTION_CHARACTERS + 1));

        assertThat(validator.validate(request)).extracting(violation -> violation.getMessage()).containsExactly("Câu hỏi quá dài.");
    }

    @Test
    void blankQuestionIsRejected() {
        assertThat(validator.validate(new ChatRequest("   "))).isNotEmpty();
    }
}
