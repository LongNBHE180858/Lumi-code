package com.lumi.web.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.lumi.IntegrationTest;
import com.lumi.domain.Authority;
import com.lumi.domain.SystemPlan;
import com.lumi.domain.User;
import com.lumi.repository.AuthorityRepository;
import com.lumi.repository.CourseEnrollmentRepository;
import com.lumi.repository.CourseOrderRepository;
import com.lumi.repository.PaymentRepository;
import com.lumi.repository.RefundRepository;
import com.lumi.repository.SystemPlanRepository;
import com.lumi.repository.UserRepository;
import com.lumi.repository.WalletTransactionRepository;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@IntegrationTest
@AutoConfigureMockMvc
@Transactional
@TestPropertySource(
    properties = {
        "lumi.payment.sepay.enabled=true",
        "lumi.payment.sepay.bank-code=MB",
        "lumi.payment.sepay.bank-name=MB Bank",
        "lumi.payment.sepay.account-number=123456789",
        "lumi.payment.sepay.account-name=LUMI",
        "lumi.payment.sepay.webhook-enabled=true",
        "lumi.payment.sepay.webhook-secret=integration-test-secret",
    }
)
@WithMockUser(username = "premium-purchase-parent", authorities = "ROLE_PARENT")
class PremiumOrderResourceIT {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    SystemPlanRepository plans;

    @Autowired
    CourseOrderRepository orders;

    @Autowired
    PaymentRepository payments;

    @Autowired
    RefundRepository refunds;

    @Autowired
    UserRepository users;

    @Autowired
    AuthorityRepository authorities;

    @Autowired
    CourseEnrollmentRepository enrollments;

    @Autowired
    WalletTransactionRepository walletTransactions;

    @BeforeEach
    void parent() {
        Authority role = authorities.findById("ROLE_PARENT").orElseGet(() -> {
            Authority created = new Authority();
            created.setName("ROLE_PARENT");
            return authorities.save(created);
        });
        User parent = new User();
        parent.setLogin("premium-purchase-parent");
        parent.setPassword("x".repeat(60));
        parent.setActivated(true);
        parent.setAuthorities(Set.of(role));
        users.saveAndFlush(parent);
        Authority instructorRole = authorities.findById("ROLE_INSTRUCTOR").orElseGet(() -> {
            Authority created = new Authority();
            created.setName("ROLE_INSTRUCTOR");
            return authorities.save(created);
        });
        User instructor = new User();
        instructor.setLogin("premium-purchase-instructor");
        instructor.setPassword("x".repeat(60));
        instructor.setActivated(true);
        instructor.setAuthorities(Set.of(instructorRole));
        users.saveAndFlush(instructor);
    }

    @Test
    void parentBuysFamilyPlanAndSeesQrWithoutStudent() throws Exception {
        SystemPlan family = plans.saveAndFlush(plan("FAMILY", "PARENT", "120000"));
        Long orderId = create(family.getId());

        assertThat(orders.findById(orderId).orElseThrow().getStudent()).isNull();
        assertThat(orders.findById(orderId).orElseThrow().getPlanSnapshot()).contains("PARENT_FAMILY");
        mvc.perform(get("/api/premium-orders/{id}/payment-info", orderId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.paymentRequired").value(true))
            .andExpect(jsonPath("$.paymentInfo.amount").value(120000))
            .andExpect(jsonPath("$.paymentInfo.currency").value("VND"));
        mvc.perform(get("/api/premium-orders/my")).andExpect(status().isOk()).andExpect(jsonPath("$[0].orderId").value(orderId));
    }

    @Test
    void signedWebhookConfirmsFamilyPlanAndPremiumCannotBeRefunded() throws Exception {
        SystemPlan family = plans.saveAndFlush(plan("FAMILY", "PARENT", "50000"));
        Long orderId = create(family.getId());
        long enrollmentCount = enrollments.count();
        long walletTransactionCount = walletTransactions.count();
        String timestamp = Long.toString(Instant.now().getEpochSecond());
        String transferAt = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
            .withZone(ZoneId.of("Asia/Ho_Chi_Minh"))
            .format(Instant.now());
        byte[] body = objectMapper.writeValueAsBytes(
            java.util.Map.of(
                "id",
                987654L,
                "gateway",
                "MB",
                "accountNumber",
                "123456789",
                "transactionDate",
                transferAt,
                "code",
                "LUMI" + orderId,
                "content",
                "LUMI" + orderId,
                "transferType",
                "in",
                "transferAmount",
                50000,
                "referenceCode",
                "BANK-987654"
            )
        );
        String signature = sign(timestamp, body);

        mvc.perform(
            post("/api/payments/sepay/webhook")
                .header("X-SePay-Timestamp", timestamp)
                .header("X-SePay-Signature", signature)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
        ).andExpect(status().isOk());
        mvc.perform(get("/api/premium-orders/{id}", orderId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("PAID"))
            .andExpect(jsonPath("$.entitlementExpiresAt").isNotEmpty());
        assertThat(payments.findFirstByOrderIdAndStatusOrderByPaidAtDesc(orderId, "SUCCESS")).isPresent();
        assertThat(enrollments.count()).isEqualTo(enrollmentCount);
        assertThat(walletTransactions.count()).isEqualTo(walletTransactionCount);
        assertThat(payments.findUncreditedSePaySales(PageRequest.of(0, 20))).noneMatch(payment ->
            orderId.equals(payment.getOrder().getId())
        );

        long refundCount = refunds.count();
        mvc.perform(
            post("/api/finance/refunds")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsBytes(
                        java.util.Map.of(
                            "orderId",
                            orderId,
                            "reason",
                            "Test",
                            "bankCode",
                            "MB",
                            "bankAccount",
                            "123456789",
                            "accountHolderName",
                            "Parent"
                        )
                    )
                )
        ).andExpect(status().isNotFound());
        assertThat(refunds.count()).isEqualTo(refundCount);
    }

    @Test
    @WithAnonymousUser
    void catalogIsPublicAndContainsParentAndInstructorPlans() throws Exception {
        SystemPlan family = plans.saveAndFlush(plan("FAMILY", "PARENT", "120000"));
        plans.saveAndFlush(plan("PERSONAL", "PARENT", "50000"));
        plans.saveAndFlush(plan("CLASS", "INSTRUCTOR", "100000"));
        plans.saveAndFlush(plan("PERSONAL", "INSTRUCTOR", "60000"));
        String catalog = mvc
            .perform(get("/api/premium-packages"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
        assertThat(catalog).contains("PARENT_FAMILY", "INSTRUCTOR_PERSONAL", "\"paymentReady\":true", family.getId().toString());
        assertThat(catalog).doesNotContain("PARENT_PERSONAL", "INSTRUCTOR_CLASS");
    }

    @Test
    @WithMockUser(username = "premium-purchase-instructor", authorities = "ROLE_INSTRUCTOR")
    void instructorCannotBuyParentPlan() throws Exception {
        SystemPlan family = plans.saveAndFlush(plan("FAMILY", "PARENT", "120000"));
        mvc.perform(
            post("/api/premium-orders")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"planId\":" + family.getId() + "}")
        ).andExpect(status().isConflict());
    }

    @Test
    @WithMockUser(username = "premium-purchase-student", authorities = { "ROLE_STUDENT", "ROLE_USER" })
    void studentCannotCreatePremiumOrder() throws Exception {
        SystemPlan family = plans.saveAndFlush(plan("FAMILY", "PARENT", "120000"));
        mvc.perform(
            post("/api/premium-orders")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"planId\":" + family.getId() + "}")
        ).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "premium-purchase-instructor", authorities = "ROLE_INSTRUCTOR")
    void instructorCannotBuyDiscontinuedClassPlan() throws Exception {
        SystemPlan classPlan = plans.saveAndFlush(plan("CLASS", "INSTRUCTOR", "100000"));
        mvc.perform(
            post("/api/premium-orders")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"planId\":" + classPlan.getId() + "}")
        ).andExpect(status().isConflict());
    }

    @Test
    void parentCannotBuyDiscontinuedPersonalPlan() throws Exception {
        SystemPlan personal = plans.saveAndFlush(plan("PERSONAL", "PARENT", "50000"));
        mvc.perform(
            post("/api/premium-orders")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"planId\":" + personal.getId() + "}")
        ).andExpect(status().isConflict());
    }

    @Test
    @WithMockUser(username = "premium-purchase-instructor", authorities = "ROLE_INSTRUCTOR")
    void instructorBuysPersonalPlan() throws Exception {
        SystemPlan personal = plans.saveAndFlush(plan("PERSONAL", "INSTRUCTOR", "60000"));
        Long orderId = create(personal.getId());
        mvc.perform(get("/api/premium-orders/{id}", orderId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.packageType").value("INSTRUCTOR_PERSONAL"));
    }

    private Long create(Long planId) throws Exception {
        String response = mvc
            .perform(
                post("/api/premium-orders")
                    .header("Idempotency-Key", UUID.randomUUID().toString())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"planId\":" + planId + "}")
            )
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("PENDING"))
            .andReturn()
            .getResponse()
            .getContentAsString();
        return objectMapper.readTree(response).get("orderId").asLong();
    }

    private SystemPlan plan(String type, String role, String price) {
        SystemPlan plan = new SystemPlan();
        plan.setName("Premium " + type);
        plan.setPrice(new BigDecimal(price));
        plan.setDurationDays(30);
        plan.setStorageQuotaMb(0L);
        plan.setAiGenerationLimit(0);
        plan.setMaxClasses(0);
        plan.setPlanType(type);
        plan.setTargetRole(role);
        plan.setStatus("AVAILABLE");
        plan.setAiLimitPeriod("PACKAGE_TERM");
        plan.setFeatures("[]");
        plan.setPackageKey(UUID.randomUUID().toString());
        plan.setUpdatedAt(Instant.now());
        return plan;
    }

    private String sign(String timestamp, byte[] body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("integration-test-secret".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        mac.update((timestamp + ".").getBytes(StandardCharsets.UTF_8));
        return "sha256=" + HexFormat.of().formatHex(mac.doFinal(body));
    }
}
