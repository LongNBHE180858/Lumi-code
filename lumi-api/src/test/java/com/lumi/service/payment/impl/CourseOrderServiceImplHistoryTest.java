package com.lumi.service.payment.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.lumi.domain.Course;
import com.lumi.domain.CourseOrder;
import com.lumi.domain.User;
import com.lumi.domain.enumeration.AccessDurationUnit;
import com.lumi.domain.enumeration.OrderStatus;
import com.lumi.repository.CourseEnrollmentRepository;
import com.lumi.repository.CourseOrderRepository;
import com.lumi.repository.CourseRepository;
import com.lumi.service.CourseCommissionService;
import com.lumi.service.CourseService;
import com.lumi.service.dto.CourseCheckoutDTO;
import com.lumi.service.dto.CourseOrderHistoryDTO;
import com.lumi.service.finance.FinanceService;
import com.lumi.service.payment.ParentPurchaseAccessService;
import com.lumi.service.payment.SePayQrService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class CourseOrderServiceImplHistoryTest {

    @Mock
    private CourseOrderRepository orderRepository;

    @Mock
    private CourseRepository courseRepository;

    @Mock
    private ParentPurchaseAccessService purchaseAccessService;

    @Mock
    private CourseService courseService;

    @Mock
    private SePayQrService sePayQrService;

    @Mock
    private CourseEnrollmentRepository enrollmentRepository;

    @Mock
    private FinanceService financeService;

    @Mock
    private CourseCommissionService courseCommissionService;

    private CourseOrderServiceImpl service;
    private User parent;
    private User student;

    @BeforeEach
    void setUp() {
        service = new CourseOrderServiceImpl(
            orderRepository,
            courseRepository,
            purchaseAccessService,
            courseService,
            JsonMapper.builder().build(),
            sePayQrService,
            enrollmentRepository,
            financeService,
            courseCommissionService
        );
        parent = new User();
        parent.setId(10L);
        student = new User();
        student.setId(20L);
        student.setLogin("child");
        student.setFirstName("Nguyễn Văn");
        student.setLastName("An");
    }

    @Test
    @SuppressWarnings("unchecked")
    void listsOnlyPaidAndRefundedOrdersTwentyPerPageNewestPaymentFirst() {
        CourseOrder paid = order(42L, OrderStatus.PAID);
        when(purchaseAccessService.getCurrentActiveParent()).thenReturn(parent);
        when(orderRepository.findByBuyerIdAndOrderTypeAndStatusIn(eq(10L), eq("COURSE"), any(), any(Pageable.class))).thenReturn(
            new PageImpl<>(List.of(paid), PageRequest.of(1, 20), 21)
        );
        when(financeService.findRefundableOrderIds(anyList())).thenReturn(Set.of());

        CourseOrderHistoryDTO history = service.getMyOrders(1);

        ArgumentCaptor<Collection<OrderStatus>> statuses = ArgumentCaptor.forClass(Collection.class);
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(orderRepository).findByBuyerIdAndOrderTypeAndStatusIn(eq(10L), eq("COURSE"), statuses.capture(), pageable.capture());
        assertThat(statuses.getValue()).containsExactlyInAnyOrder(OrderStatus.PAID, OrderStatus.REFUNDED);
        assertThat(pageable.getValue().getPageNumber()).isEqualTo(1);
        assertThat(pageable.getValue().getPageSize()).isEqualTo(20);
        assertThat(pageable.getValue().getSort()).isEqualTo(Sort.by(Sort.Order.desc("paidAt"), Sort.Order.desc("id")));

        assertThat(history.getTotalElements()).isEqualTo(21);
        assertThat(history.getTotalPages()).isEqualTo(2);
        CourseOrderHistoryDTO.OrderItem item = history.getContent().get(0);
        assertThat(item.getOrderCode()).isEqualTo("LUMI42");
        assertThat(item.getCourseTitle()).isEqualTo("Toán 6");
        assertThat(item.getStudentName()).isEqualTo("Nguyễn Văn An");
        assertThat(item.getStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(item.getFinalPrice()).isEqualByComparingTo("110000");
    }

    @Test
    void marksOnlyOrdersFinanceAllowsAsRefundable() {
        CourseOrder recent = order(42L, OrderStatus.PAID);
        CourseOrder old = order(41L, OrderStatus.PAID);
        CourseOrder refunded = order(40L, OrderStatus.REFUNDED);
        when(purchaseAccessService.getCurrentActiveParent()).thenReturn(parent);
        when(orderRepository.findByBuyerIdAndOrderTypeAndStatusIn(eq(10L), eq("COURSE"), any(), any(Pageable.class))).thenReturn(
            new PageImpl<>(List.of(recent, old, refunded), PageRequest.of(0, 20), 3)
        );
        when(financeService.findRefundableOrderIds(List.of(recent, old, refunded))).thenReturn(Set.of(42L));

        CourseOrderHistoryDTO history = service.getMyOrders(0);

        assertThat(history.getContent())
            .extracting(CourseOrderHistoryDTO.OrderItem::getOrderId, CourseOrderHistoryDTO.OrderItem::isRefundable)
            .containsExactly(tuple(42L, true), tuple(41L, false), tuple(40L, false));
    }

    @Test
    void rejectsNegativePage() {
        assertThatThrownBy(() -> service.getMyOrders(-1)).isInstanceOfSatisfying(ResponseStatusException.class, e ->
            assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST)
        );
        verifyNoInteractions(orderRepository, purchaseAccessService, financeService);
    }

    @Test
    void includesPlatformVatWithinFeeAndWithholdsInstructorTaxAfterFee() {
        User instructor = new User();
        instructor.setId(30L);
        Course course = new Course();
        course.setAuthor(instructor);
        when(courseCommissionService.getLumiPercent()).thenReturn(new BigDecimal("20"));
        when(courseCommissionService.getTaxRates()).thenReturn(
            new CourseCommissionService.TaxRates(new BigDecimal("5"), new BigDecimal("2"), new BigDecimal("8"))
        );
        when(courseCommissionService.getInstructorPercent(new BigDecimal("20"))).thenReturn(new BigDecimal("80"));
        CourseCheckoutDTO checkout = CourseCheckoutDTO.builder()
            .originalPrice(new BigDecimal("1000000"))
            .finalPrice(new BigDecimal("1000000"))
            .taxAmount(BigDecimal.ZERO)
            .accessDurationValue(30)
            .accessDurationUnit(AccessDurationUnit.DAY)
            .build();

        CourseOrder created = ReflectionTestUtils.invokeMethod(
            service,
            "buildOrder",
            parent,
            student,
            course,
            checkout,
            "order-key",
            Instant.now()
        );

        assertThat(created).isNotNull();
        assertThat(created.getPlatformAmount()).isEqualByComparingTo("200000");
        assertThat(created.getInstructorAmount()).isEqualByComparingTo("730000");
        assertThat(created.getPricingSnapshot()).contains(
            "\"withheldTaxAmount\":70000",
            "\"instructorVatRate\":0.05",
            "\"instructorPitRate\":0.02",
            "\"instructorBeforeTaxAmount\":800000",
            "\"serviceFeeVatAmount\":14815"
        );
    }

    @Test
    void usesConfiguredTaxRatesAndKeepsThemOnTheOrder() {
        User instructor = new User();
        instructor.setId(30L);
        Course course = new Course();
        course.setAuthor(instructor);
        when(courseCommissionService.getLumiPercent()).thenReturn(new BigDecimal("20"));
        when(courseCommissionService.getTaxRates()).thenReturn(
            new CourseCommissionService.TaxRates(new BigDecimal("6"), new BigDecimal("3"), new BigDecimal("10"))
        );
        when(courseCommissionService.getInstructorPercent(new BigDecimal("20"))).thenReturn(new BigDecimal("80"));
        CourseCheckoutDTO checkout = CourseCheckoutDTO.builder()
            .originalPrice(new BigDecimal("1000000"))
            .finalPrice(new BigDecimal("1000000"))
            .taxAmount(BigDecimal.ZERO)
            .accessDurationValue(30)
            .accessDurationUnit(AccessDurationUnit.DAY)
            .build();

        CourseOrder created = ReflectionTestUtils.invokeMethod(
            service,
            "buildOrder",
            parent,
            student,
            course,
            checkout,
            "configured-tax",
            Instant.now()
        );

        assertThat(created).isNotNull();
        assertThat(created.getInstructorAmount()).isEqualByComparingTo("710000");
        assertThat(created.getPricingSnapshot()).contains(
            "\"vatAmount\":60000",
            "\"pitAmount\":30000",
            "\"serviceFeeVatAmount\":18182",
            "\"instructorVatRate\":0.06",
            "\"instructorPitRate\":0.03",
            "\"serviceFeeVatRate\":0.10"
        );
    }

    private CourseOrder order(Long id, OrderStatus status) {
        Course course = new Course();
        course.setId(5L);
        course.setTitle("Toán 6");
        CourseOrder order = new CourseOrder();
        order.setId(id);
        order.setBuyer(parent);
        order.setStudent(student);
        order.setCourse(course);
        order.setStatus(status);
        order.setFinalPrice(new BigDecimal("110000"));
        order.setPaidAt(Instant.now().minus(1, ChronoUnit.DAYS));
        return order;
    }
}
