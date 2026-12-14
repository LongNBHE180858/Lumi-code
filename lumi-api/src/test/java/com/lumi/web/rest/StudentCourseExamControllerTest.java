package com.lumi.web.rest;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.lumi.service.StudentCourseExamService;
import com.lumi.service.dto.StudentCourseExamAnswerRequestDTO;
import com.lumi.service.dto.StudentCourseExamAnswerResponseDTO;
import com.lumi.service.dto.StudentCourseExamAttemptScoreDTO;
import com.lumi.service.dto.StudentCourseExamOverviewResponseDTO;
import com.lumi.service.dto.StudentCourseExamResultResponseDTO;
import com.lumi.service.dto.StudentCourseExamSubmitResponseDTO;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class StudentCourseExamControllerTest {

    StudentCourseExamService service;
    MockMvc mvc;
    final String path = "/api/student/courses/20/exams/30/attempts/50/answers";

    @BeforeEach
    void setUp() {
        service = mock(StudentCourseExamService.class);
        mvc = MockMvcBuilders.standaloneSetup(new StudentCourseExamController(service)).build();
        when(service.saveAnswer(eq(20L), eq(30L), eq(50L), any())).thenAnswer(call -> {
            StudentCourseExamAnswerRequestDTO request = call.getArgument(3);
            return StudentCourseExamAnswerResponseDTO.builder()
                .attemptId(50L)
                .questionId(request.getQuestionId())
                .optionId(request.getOptionId())
                .rowVersion(1L)
                .lastSavedAt(Instant.now())
                .build();
        });
    }

    @Test
    void overviewShowsUnlimitedAttemptsAndPersistentPassedState() throws Exception {
        when(service.getOverview(20L, 30L)).thenReturn(
            StudentCourseExamOverviewResponseDTO.builder()
                .examId(30L)
                .maxAttempts(null)
                .remainingAttempts(null)
                .usedAttempts(2)
                .hasPassed(true)
                .completedAttempts(2)
                .canStart(true)
                .bestAttempt(
                    StudentCourseExamAttemptScoreDTO.builder()
                        .attemptId(50L)
                        .earnedScore(BigDecimal.valueOf(8))
                        .totalScore(BigDecimal.TEN)
                        .scorePercent(BigDecimal.valueOf(80))
                        .passed(true)
                        .build()
                )
                .latestAttempt(
                    StudentCourseExamAttemptScoreDTO.builder()
                        .attemptId(51L)
                        .earnedScore(BigDecimal.valueOf(5))
                        .totalScore(BigDecimal.TEN)
                        .scorePercent(BigDecimal.valueOf(50))
                        .passed(false)
                        .build()
                )
                .build()
        );
        mvc.perform(get("/api/student/courses/20/exams/30"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.maxAttempts").hasJsonPath())
            .andExpect(jsonPath("$.data.maxAttempts").isEmpty())
            .andExpect(jsonPath("$.data.remainingAttempts").isEmpty())
            .andExpect(jsonPath("$.data.hasPassed").value(true))
            .andExpect(jsonPath("$.data.canStart").value(true))
            .andExpect(jsonPath("$.data.bestAttempt.scorePercent").value(80))
            .andExpect(jsonPath("$.data.latestAttempt.passed").value(false));
    }

    @Test
    void submitsWithVersionAndReturnsReceiptWithoutPrematureScoreRelease() throws Exception {
        when(service.submitAttempt(eq(20L), eq(30L), eq(50L), any())).thenReturn(
            StudentCourseExamSubmitResponseDTO.builder()
                .attemptId(50L)
                .examId(30L)
                .status("SUBMITTED")
                .rowVersion(2L)
                .submittedAt(Instant.now())
                .build()
        );
        mvc.perform(post(path.replace("/answers", "/submit")).contentType(MediaType.APPLICATION_JSON).content("{\"rowVersion\":1}"))
            .andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.data.status").value("SUBMITTED"))
            .andExpect(jsonPath("$.data.rowVersion").value(2))
            .andExpect(jsonPath("$.data.score").doesNotExist())
            .andExpect(jsonPath("$.data.feedback").doesNotExist());
    }

    @Test
    void resultEndpointReturnsOriginalPointsAndPercentage() throws Exception {
        when(service.getResult(20L, 30L, 50L)).thenReturn(
            StudentCourseExamResultResponseDTO.builder()
                .attemptId(50L)
                .examId(30L)
                .earnedScore(BigDecimal.valueOf(8))
                .totalScore(BigDecimal.TEN)
                .scorePercent(BigDecimal.valueOf(80))
                .passPercent(BigDecimal.valueOf(60))
                .passed(true)
                .resultAvailable(true)
                .feedback(List.of())
                .build()
        );
        mvc.perform(get(path.replace("/answers", "/result")))
            .andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.data.earnedScore").value(8))
            .andExpect(jsonPath("$.data.totalScore").value(10))
            .andExpect(jsonPath("$.data.scorePercent").value(80))
            .andExpect(jsonPath("$.data.passed").value(true));
    }

    @Test
    void pendingResultSerializesHiddenScoresAsNull() throws Exception {
        when(service.getResult(20L, 30L, 50L)).thenReturn(
            StudentCourseExamResultResponseDTO.builder()
                .attemptId(50L)
                .resultAvailable(false)
                .answersAvailable(false)
                .feedback(List.of())
                .build()
        );
        mvc.perform(get(path.replace("/answers", "/result")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.earnedScore").isEmpty())
            .andExpect(jsonPath("$.data.scorePercent").isEmpty())
            .andExpect(jsonPath("$.data.passed").isEmpty())
            .andExpect(jsonPath("$.data.feedback").isEmpty());
    }

    @Test
    void submissionRequiresNonnegativeVersion() throws Exception {
        mvc.perform(post(path.replace("/answers", "/submit")).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(
            status().isBadRequest()
        );
        mvc.perform(
            post(path.replace("/answers", "/submit")).contentType(MediaType.APPLICATION_JSON).content("{\"rowVersion\":-1}")
        ).andExpect(status().isBadRequest());
        mvc.perform(post(path.replace("/answers", "/submit")).contentType(MediaType.APPLICATION_JSON)).andExpect(status().isBadRequest());
        verify(service, never()).submitAttempt(any(), any(), any(), any());
    }

    @Test
    void savesOneAnswerAndReturnsVersionWithoutCorrectness() throws Exception {
        mvc.perform(
            put(path)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"questionId":40,"optionId":41,"rowVersion":0}
                    """
                )
        )
            .andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.status").value(200))
            .andExpect(jsonPath("$.code").value(1000))
            .andExpect(jsonPath("$.data.optionId").value(41))
            .andExpect(jsonPath("$.data.rowVersion").value(1))
            .andExpect(jsonPath("$.data.isCorrect").doesNotExist())
            .andExpect(jsonPath("$.data.correctOptionId").doesNotExist());
    }

    @Test
    void nullOptionIsAcceptedForClearingSelection() throws Exception {
        mvc.perform(
            put(path)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"questionId":40,"optionId":null,"rowVersion":0}
                    """
                )
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.optionId").isEmpty());
    }

    @Test
    void missingQuestionOrVersionIsRejectedBeforeService() throws Exception {
        mvc.perform(put(path).contentType(MediaType.APPLICATION_JSON).content("{\"optionId\":41,\"rowVersion\":0}")).andExpect(
            status().isBadRequest()
        );
        mvc.perform(put(path).contentType(MediaType.APPLICATION_JSON).content("{\"questionId\":40,\"optionId\":41}")).andExpect(
            status().isBadRequest()
        );
        verify(service, never()).saveAnswer(any(), any(), any(), any());
    }

    @Test
    void negativeValuesAreRejectedBeforeService() throws Exception {
        mvc.perform(
            put(path).contentType(MediaType.APPLICATION_JSON).content("{\"questionId\":40,\"optionId\":-1,\"rowVersion\":0}")
        ).andExpect(status().isBadRequest());
        mvc.perform(
            put(path).contentType(MediaType.APPLICATION_JSON).content("{\"questionId\":40,\"optionId\":41,\"rowVersion\":-1}")
        ).andExpect(status().isBadRequest());
        verify(service, never()).saveAnswer(any(), any(), any(), any());
    }

    @Test
    void malformedPathIdUsesExistingErrorResponse() throws Exception {
        mvc.perform(
            put(path.replace("/50/", "/abc/"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"questionId\":40,\"optionId\":41,\"rowVersion\":0}")
        )
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value(400));
    }
}
