package com.lumi.service.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lumi.config.SePayProperties;
import com.lumi.domain.Authority;
import com.lumi.domain.CourseOrder;
import com.lumi.domain.SystemPlan;
import com.lumi.domain.User;
import com.lumi.domain.enumeration.OrderStatus;
import com.lumi.repository.PaymentRepository;
import com.lumi.repository.PremiumOrderRepository;
import com.lumi.repository.PremiumPlanRepository;
import com.lumi.repository.PremiumWebhookEventRepository;
import com.lumi.repository.UserRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class PremiumOrderServiceTest {

    @Mock
    PremiumPlanRepository plans;

    @Mock
    PremiumOrderRepository orders;

    @Mock
    UserRepository users;

    @Mock
    SePayQrService qrService;

    @Mock
    PaymentRepository payments;

    @Mock
    PremiumWebhookEventRepository webhookEvents;

    PremiumOrderService service;
    User parent;

    @BeforeEach
    void setUp() {
        SePayProperties config = new SePayProperties();
        config.setEnabled(true);
        config.setWebhookEnabled(true);
        config.setBankCode("MB");
        config.setBankName("MB Bank");
        config.setAccountNumber("123456789");
        config.setAccountName("LUMI");
        config.setWebhookSecret("test-secret");
        service = new PremiumOrderService(plans, orders, users, qrService, new ObjectMapper(), config, payments, webhookEvents);
        parent = new User();
        parent.setId(19L);
        parent.setActivated(true);
        Authority role = new Authority();
        role.setName("ROLE_PARENT");
        parent.setAuthorities(Set.of(role));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("premium-parent", "password"));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createsFamilyOrderWithoutStudentAndFreezesPlanAndPrice() {
        SystemPlan plan = plan("FAMILY", "PARENT", "AVAILABLE", "120000");
        when(users.findOneByLogin("premium-parent")).thenReturn(Optional.of(parent));
        when(users.findForPurchaseAccess(19L)).thenReturn(Optional.of(parent));
        when(plans.findByIdForUpdate(5L)).thenReturn(Optional.of(plan));
        when(orders.findByBuyerIdAndOrderTypeAndStatus(19L, "PREMIUM", OrderStatus.PAID)).thenReturn(List.of());
        when(orders.findByBuyerIdAndOrderTypeAndStatus(19L, "PREMIUM", OrderStatus.PENDING)).thenReturn(List.of());
        when(orders.saveAndFlush(any(CourseOrder.class))).thenAnswer(call -> {
            CourseOrder order = call.getArgument(0);
            order.setId(31L);
            return order;
        });

        var result = service.create(5L, UUID.randomUUID());

        ArgumentCaptor<CourseOrder> saved = ArgumentCaptor.forClass(CourseOrder.class);
        verify(orders).saveAndFlush(saved.capture());
        CourseOrder order = saved.getValue();
        assertThat(order.getStudent()).isNull();
        assertThat(order.getCourse()).isNull();
        assertThat(order.getBuyer()).isSameAs(parent);
        assertThat(order.getOrderType()).isEqualTo("PREMIUM");
        assertThat(order.getFinalPrice()).isEqualByComparingTo("120000");
        assertThat(order.getPlanSnapshot()).contains("PARENT_FAMILY", "coveredPeople", "120000");
        assertThat(order.getPricingSnapshot()).contains("refundable", "false");
        assertThat(result.status()).isEqualTo(OrderStatus.PENDING);
        assertThat(result.paymentRequired()).isTrue();
    }

    @Test
    void catalogExcludesDiscontinuedPackageTypes() {
        when(plans.findByStatusOrderByPriceAscIdAsc("AVAILABLE")).thenReturn(
            List.of(
                plan("PERSONAL", "PARENT", "AVAILABLE", "50000"),
                plan("FAMILY", "PARENT", "AVAILABLE", "120000"),
                plan("PERSONAL", "INSTRUCTOR", "AVAILABLE", "60000"),
                plan("CLASS", "INSTRUCTOR", "AVAILABLE", "100000"),
                plan("PERSONAL", "PARENT", "AVAILABLE", "0")
            )
        );

        var result = service.availablePlans();

        assertThat(result).hasSize(2);
        assertThat(result)
            .extracting(item -> item.packageType())
            .containsExactly("PARENT_FAMILY", "INSTRUCTOR_PERSONAL");
    }

    @Test
    void rejectsInstructorPlanForParentBuyer() {
        when(users.findOneByLogin("premium-parent")).thenReturn(Optional.of(parent));
        when(users.findForPurchaseAccess(19L)).thenReturn(Optional.of(parent));
        when(plans.findByIdForUpdate(5L)).thenReturn(Optional.of(plan("CLASS", "INSTRUCTOR", "AVAILABLE", "100000")));

        assertThatThrownBy(() -> service.create(5L, UUID.randomUUID())).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void rejectsDiscontinuedClassPlanForInstructor() {
        Authority role = new Authority();
        role.setName("ROLE_INSTRUCTOR");
        parent.setAuthorities(Set.of(role));
        when(users.findOneByLogin("premium-parent")).thenReturn(Optional.of(parent));
        when(users.findForPurchaseAccess(19L)).thenReturn(Optional.of(parent));
        when(plans.findByIdForUpdate(5L)).thenReturn(Optional.of(plan("CLASS", "INSTRUCTOR", "AVAILABLE", "100000")));
        assertThatThrownBy(() -> service.create(5L, UUID.randomUUID())).isInstanceOf(ResponseStatusException.class);
        verify(orders, never()).saveAndFlush(any());
    }

    @Test
    void rejectsDiscontinuedParentPersonalPlan() {
        when(users.findOneByLogin("premium-parent")).thenReturn(Optional.of(parent));
        when(users.findForPurchaseAccess(19L)).thenReturn(Optional.of(parent));
        when(plans.findByIdForUpdate(5L)).thenReturn(Optional.of(plan("PERSONAL", "PARENT", "AVAILABLE", "50000")));
        assertThatThrownBy(() -> service.create(5L, UUID.randomUUID())).isInstanceOf(ResponseStatusException.class);
        verify(orders, never()).saveAndFlush(any());
    }

    private SystemPlan plan(String type, String role, String status, String price) {
        SystemPlan plan = new SystemPlan();
        plan.setId(5L);
        plan.setName("Gói thử");
        plan.setPlanType(type);
        plan.setTargetRole(role);
        plan.setStatus(status);
        plan.setPackageKey("package-key");
        plan.setPrice(new BigDecimal(price));
        plan.setDurationDays(30);
        plan.setStorageQuotaMb(1024L);
        plan.setAiGenerationLimit(10);
        plan.setAiLimitPeriod("MONTH");
        plan.setFeatures("[\"AI_REQUESTS\"]");
        return plan;
    }
}
