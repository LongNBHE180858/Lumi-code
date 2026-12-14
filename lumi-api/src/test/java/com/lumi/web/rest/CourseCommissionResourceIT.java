package com.lumi.web.rest;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lumi.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@IntegrationTest
@AutoConfigureMockMvc
@TestPropertySource(
    properties = "spring.autoconfigure.exclude=org.springframework.ai.model.google.genai.autoconfigure.embedding.GoogleGenAiEmbeddingConnectionAutoConfiguration,org.springframework.ai.model.google.genai.autoconfigure.embedding.GoogleGenAiTextEmbeddingAutoConfiguration"
)
class CourseCommissionResourceIT {

    @Autowired
    MockMvc mvc;

    @Test
    @Transactional
    @WithMockUser(roles = "ADMIN")
    void adminCanSaveTaxRatesInSettings() throws Exception {
        mvc.perform(
            put("/api/settings/course-commission/tax-rates")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"instructorVatPercent\":6,\"instructorPitPercent\":3,\"lumiVatPercent\":10}")
        )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.maxLumiPercent").value(91));

        mvc.perform(get("/api/settings/course-commission"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.taxRates.instructorVatPercent").value(6))
            .andExpect(jsonPath("$.taxRates.instructorPitPercent").value(3))
            .andExpect(jsonPath("$.taxRates.lumiVatPercent").value(10));
    }

    @Test
    @WithMockUser(roles = "INSTRUCTOR")
    void instructorCannotChangeTaxRates() throws Exception {
        mvc.perform(
            put("/api/settings/course-commission/tax-rates")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"instructorVatPercent\":6,\"instructorPitPercent\":3,\"lumiVatPercent\":10}")
        ).andExpect(status().isForbidden());
    }
}
