package com.lumi.web.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lumi.IntegrationTest;
import com.lumi.domain.CourseOrder;
import com.lumi.domain.User;
import com.lumi.domain.enumeration.OrderStatus;
import com.lumi.repository.CourseOrderRepository;
import com.lumi.repository.UserRepository;
import jakarta.validation.Validator;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@IntegrationTest
class OrderStudentConstraintIT {

    @Autowired
    Validator validator;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    CourseOrderRepository orders;

    @Autowired
    UserRepository users;

    @Test
    void courseOrderRequiresStudentInJavaValidation() {
        CourseOrder order = new CourseOrder();
        order.setOrderType("COURSE");
        assertThat(validator.validate(order))
            .extracting(violation -> violation.getPropertyPath().toString())
            .contains("studentPresentWhenRequired");

        order.setOrderType("PREMIUM");
        assertThat(validator.validate(order))
            .extracting(violation -> violation.getPropertyPath().toString())
            .doesNotContain("studentPresentWhenRequired");
    }

    @Test
    void databaseRejectsCourseOrderWithoutStudent() {
        assertThatThrownBy(() -> insertOrder(-99999991L, "COURSE"))
            .isInstanceOf(DataIntegrityViolationException.class)
            .hasMessageContaining("chk_orders_non_premium_student");
    }

    @Test
    @Transactional
    void databaseAllowsPremiumOrderWithoutStudent() {
        insertOrder(-99999992L, "PREMIUM");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM orders WHERE id = ?", Integer.class, -99999992L)).isEqualTo(1);
    }

    @Test
    @Transactional
    void premiumOrderWithoutStudentPersistsThroughJpa() {
        CourseOrder order = new CourseOrder();
        order.setOrderType("PREMIUM");
        order.setStatus(OrderStatus.PENDING);
        order.setOriginalPrice(BigDecimal.ONE);
        order.setFinalPrice(BigDecimal.ONE);
        order.setExpiresAt(Instant.now().plusSeconds(900));
        order.setUpdatedAt(Instant.now());

        CourseOrder saved = orders.saveAndFlush(order);
        assertThat(saved.getStudent()).isNull();
        assertThat(jdbc.queryForObject("SELECT student_id FROM orders WHERE id = ?", Long.class, saved.getId())).isNull();
    }

    @Test
    @Transactional
    void courseOrderWithStudentStillPersists() {
        User student = new User();
        student.setLogin("constraint-course-student");
        student.setPassword("x".repeat(60));
        student.setActivated(true);
        student = users.saveAndFlush(student);

        CourseOrder order = new CourseOrder();
        order.setOrderType("COURSE");
        order.setStatus(OrderStatus.PENDING);
        order.setStudent(student);
        order.setOriginalPrice(BigDecimal.ONE);
        order.setFinalPrice(BigDecimal.ONE);
        order.setExpiresAt(Instant.now().plusSeconds(900));
        order.setUpdatedAt(Instant.now());

        CourseOrder saved = orders.saveAndFlush(order);
        assertThat(saved.getStudent().getId()).isEqualTo(student.getId());
        assertThat(orders.findForPaymentUpdate(saved.getId())).isPresent();
        saved.setStatus(OrderStatus.PAID);
        saved.setPaidAt(Instant.now());
        assertThat(orders.saveAndFlush(saved).getStatus()).isEqualTo(OrderStatus.PAID);
    }

    private void insertOrder(Long id, String type) {
        jdbc.update(
            "INSERT INTO orders (id, original_price, final_price, order_type, expires_at, updated_at) VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
            id,
            BigDecimal.ONE,
            BigDecimal.ONE,
            type
        );
    }
}
