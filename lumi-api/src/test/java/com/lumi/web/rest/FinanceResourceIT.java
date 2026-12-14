package com.lumi.web.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lumi.IntegrationTest;
import com.lumi.domain.enumeration.TransactionType;
import com.lumi.repository.PayoutRequestRepository;
import com.lumi.repository.WalletTransactionRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
@AutoConfigureMockMvc
@TestPropertySource(
    properties = "spring.autoconfigure.exclude=org.springframework.ai.model.google.genai.autoconfigure.embedding.GoogleGenAiEmbeddingConnectionAutoConfiguration,org.springframework.ai.model.google.genai.autoconfigure.embedding.GoogleGenAiTextEmbeddingAutoConfiguration"
)
class FinanceResourceIT {

    @Autowired
    MockMvc mvc;

    @Autowired
    PayoutRequestRepository payouts;

    @Autowired
    WalletTransactionRepository transactions;

    @Test
    void instructorCursorQueriesExecuteOnPostgres() {
        assertThat(payouts.findInstructorPage(-1L, Long.MAX_VALUE, "", PageRequest.of(0, 11))).isEmpty();
        assertThat(payouts.sumProcessingAmount(-1L)).isZero();
        assertThat(
            transactions.findInstructorPage(-1L, Long.MAX_VALUE, List.of(TransactionType.SALE), "", -1L, PageRequest.of(0, 11))
        ).isEmpty();
        assertThat(transactions.findInstructorTaxPage(-1L, Long.MAX_VALUE, -1L, PageRequest.of(0, 11))).isEmpty();
    }

    @Test
    @WithMockUser
    void generatedFinancialCrudIsBlocked() throws Exception {
        mvc.perform(get("/api/instructor-wallets")).andExpect(status().isForbidden());
        mvc.perform(get("/api/wallet-transactions")).andExpect(status().isForbidden());
        mvc.perform(get("/api/payout-requests")).andExpect(status().isForbidden());
        mvc.perform(get("/api/refunds")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "PARENT")
    void parentCannotReadAdminFinance() throws Exception {
        mvc.perform(get("/api/finance/admin/refunds")).andExpect(status().isForbidden());
        mvc.perform(get("/api/finance/admin/payouts")).andExpect(status().isForbidden());
        mvc.perform(get("/api/finance/admin/taxes")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "INSTRUCTOR")
    void instructorCannotReadParentRefunds() throws Exception {
        mvc.perform(get("/api/finance/refunds/my")).andExpect(status().isForbidden());
        mvc.perform(get("/api/finance/admin/taxes")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminCanReadFinancialQueues() throws Exception {
        mvc.perform(get("/api/finance/admin/refunds").param("page", "0").param("size", "10"))
            .andExpect(status().isOk())
            .andExpect(header().exists("X-Total-Count"));
        mvc.perform(get("/api/finance/admin/payouts").param("page", "0").param("size", "10"))
            .andExpect(status().isOk())
            .andExpect(header().exists("X-Total-Count"));
        mvc.perform(get("/api/finance/admin/taxes").param("page", "0").param("size", "10"))
            .andExpect(status().isOk())
            .andExpect(header().exists("X-Total-Count"));
        mvc.perform(get("/api/finance/admin/refunds").param("size", "0")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/finance/admin/payouts").param("page", "-1")).andExpect(status().isBadRequest());
    }
}
