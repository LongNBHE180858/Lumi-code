package com.lumi.service.finance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.lumi.domain.*;
import com.lumi.domain.enumeration.OrderStatus;
import com.lumi.domain.enumeration.TransactionType;
import com.lumi.repository.*;
import com.lumi.security.SensitiveDataCipher;
import com.lumi.service.BankAccountLookupService;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class FinanceServiceTest {

    @Mock
    UserRepository users;

    @Mock
    InstructorWalletRepository wallets;

    @Mock
    WalletTransactionRepository transactions;

    @Mock
    PayoutRequestRepository payouts;

    @Mock
    RefundRepository refunds;

    @Mock
    CourseOrderRepository orders;

    @Mock
    PaymentRepository payments;

    @Mock
    CourseEnrollmentRepository enrollments;

    @Mock
    AuditLogRepository audits;

    @Mock
    TeacherVerificationRepository teacherVerifications;

    @Mock
    SensitiveDataCipher sensitiveDataCipher;

    @Mock
    BankAccountLookupService bankAccountLookupService;

    @InjectMocks
    FinanceService service;

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    private void login(String name) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(name, "test"));
    }

    @Test
    void paidCourseCreditsPendingBalanceOnce() {
        User instructor = new User();
        instructor.setId(7L);
        Course course = new Course();
        course.setAuthor(instructor);
        CourseOrder order = new CourseOrder();
        order.setId(12L);
        order.setCourse(course);
        order.setInstructorAmount(new BigDecimal("80000.00"));
        InstructorWallet wallet = new InstructorWallet();
        wallet.setId(3L);
        wallet.setPendingAmount(BigDecimal.ZERO);
        wallet.setAvailableAmount(BigDecimal.ZERO);
        wallet.setRowVersion(0L);
        when(transactions.findByIdempotencyKey("sale:12")).thenReturn(Optional.empty(), Optional.of(new WalletTransaction()));
        when(wallets.lockByInstructorId(7L)).thenReturn(Optional.of(wallet));
        when(wallets.save(wallet)).thenReturn(wallet);
        when(transactions.save(any(WalletTransaction.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.creditSale(order, Instant.parse("2026-11-17T00:00:00Z"));
        service.creditSale(order, Instant.parse("2026-11-17T00:00:00Z"));

        assertThat(wallet.getPendingAmount()).isEqualByComparingTo("80000.00");
        assertThat(wallet.getAvailableAmount()).isEqualByComparingTo("0");
        assertThat(wallet.getRowVersion()).isEqualTo(1L);
        verify(transactions, times(1)).save(
            argThat(
                tx ->
                    tx.getType() == TransactionType.SALE &&
                    "sale:12".equals(tx.getIdempotencyKey()) &&
                    "PENDING".equals(tx.getBalanceBucket())
            )
        );
    }

    @Test
    void releaseMovesOnlyUnrefundedRevenueToAvailable() {
        CourseOrder order = new CourseOrder();
        order.setId(12L);
        InstructorWallet wallet = new InstructorWallet();
        wallet.setId(3L);
        wallet.setPendingAmount(new BigDecimal("60000.00"));
        wallet.setAvailableAmount(BigDecimal.ZERO);
        wallet.setRowVersion(0L);
        WalletTransaction sale = new WalletTransaction();
        sale.setId(9L);
        sale.setWallet(wallet);
        sale.setOrder(order);
        sale.setType(TransactionType.SALE);
        sale.setAmount(new BigDecimal("80000.00"));
        sale.setStatus("PENDING");
        WalletTransaction reversal = new WalletTransaction();
        reversal.setAmount(new BigDecimal("-20000.00"));
        when(transactions.findByTypeAndStatusAndOccurredAtBefore(eq(TransactionType.SALE), eq("PENDING"), any(Instant.class))).thenReturn(
            List.of(sale)
        );
        when(payments.findUncreditedSePaySales(PageRequest.of(0, 100))).thenReturn(List.of());
        when(wallets.lockById(3L)).thenReturn(Optional.of(wallet));
        when(transactions.findByIdempotencyKey("release:9:available")).thenReturn(Optional.empty());
        when(transactions.findAllByOrderIdAndType(12L, TransactionType.REFUND)).thenReturn(List.of(reversal));

        service.releaseEligibleSales();

        assertThat(wallet.getPendingAmount()).isEqualByComparingTo("0");
        assertThat(wallet.getAvailableAmount()).isEqualByComparingTo("60000.00");
        assertThat(sale.getStatus()).isEqualTo("RELEASED");
        verify(transactions, times(2)).save(any(WalletTransaction.class));
    }

    @Test
    void payoutSubmissionReservesAvailableMoney() {
        login("teacher");
        User instructor = new User();
        instructor.setId(7L);
        InstructorWallet wallet = new InstructorWallet();
        wallet.setId(3L);
        wallet.setPendingAmount(BigDecimal.ZERO);
        wallet.setAvailableAmount(new BigDecimal("150000"));
        wallet.setInstructor(instructor);
        wallet.setRowVersion(0L);
        when(users.findOneByLogin("teacher")).thenReturn(Optional.of(instructor));
        TeacherVerification verified = new TeacherVerification();
        verified.setVerificationStatus("APPROVED");
        verified.setBankCode("VCB");
        verified.setBankAccountEncrypted("encrypted");
        verified.setAccountHolderName("Teacher");
        Instant approvedAt = Instant.now().minusSeconds(3600);
        verified.setApprovedAt(approvedAt);
        when(teacherVerifications.findFirstByUserIdAndNationalIdHashIsNotNullOrderByIdDesc(7L)).thenReturn(Optional.of(verified));
        when(sensitiveDataCipher.decrypt("encrypted")).thenReturn("123456");
        when(bankAccountLookupService.buildVietQrImageUrl("VCB", "123456", "Teacher")).thenReturn(
            "https://img.vietqr.io/image/VCB-123456-compact2.png?accountName=Teacher"
        );
        when(wallets.lockByInstructorId(7L)).thenReturn(Optional.of(wallet));
        when(payouts.saveAndFlush(any(PayoutRequest.class))).thenAnswer(invocation -> {
            PayoutRequest request = invocation.getArgument(0);
            request.setId(5L);
            return request;
        });

        var result = service.requestPayout(new FinanceDTOs.PayoutCreate(new BigDecimal("50000")));

        assertThat(result.status()).isEqualTo("PENDING");
        assertThat(result.bankAccount()).isEqualTo("123456");
        assertThat(result.bankVerifiedAt()).isEqualTo(approvedAt);
        assertThat(result.bankVerificationStatus()).isEqualTo("APPROVED");
        assertThat(result.qrImageUrl()).contains("&amount=50000&addInfo=LUMIRUT5");
        assertThat(wallet.getAvailableAmount()).isEqualByComparingTo("100000");
        verify(transactions).save(
            argThat(
                tx ->
                    tx.getType() == TransactionType.PAYOUT &&
                    tx.getAmount().compareTo(new BigDecimal("-50000")) == 0 &&
                    "RESERVED".equals(tx.getStatus())
            )
        );
    }

    @Test
    void payoutRequiresApprovedBankProfile() {
        login("teacher");
        User instructor = new User();
        instructor.setId(7L);
        when(users.findOneByLogin("teacher")).thenReturn(Optional.of(instructor));
        when(teacherVerifications.findFirstByUserIdAndNationalIdHashIsNotNullOrderByIdDesc(7L)).thenReturn(Optional.empty());

        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
            service.requestPayout(new FinanceDTOs.PayoutCreate(new BigDecimal("50000")))
        ).isInstanceOf(ResponseStatusException.class);
        verifyNoInteractions(wallets, payouts, transactions);
    }

    @Test
    void payoutViewDistinguishesPendingFromUnverifiedBankAccount() {
        User instructor = new User();
        instructor.setId(7L);
        instructor.setLogin("teacher");
        InstructorWallet wallet = new InstructorWallet();
        wallet.setInstructor(instructor);
        PayoutRequest payout = new PayoutRequest();
        payout.setId(5L);
        payout.setWallet(wallet);
        payout.setAmount(new BigDecimal("50000"));
        payout.setBankCode("VCB");
        payout.setBankAccount("123456");
        payout.setAccountHolderName("Teacher");
        payout.setCreatedAt(Instant.now());
        TeacherVerification profile = new TeacherVerification();
        profile.setVerificationStatus("PENDING");
        profile.setBankCode("VCB");
        profile.setBankAccountEncrypted("encrypted");
        profile.setAccountHolderName("Teacher");
        when(payouts.findAll(any(Pageable.class))).thenReturn(new PageImpl<>(List.of(payout)));
        when(teacherVerifications.findFirstByUserIdAndNationalIdHashIsNotNullOrderByIdDesc(7L)).thenReturn(Optional.of(profile));
        when(sensitiveDataCipher.decrypt("encrypted")).thenReturn("123456");

        assertThat(service.allPayouts(0, 10).getContent().getFirst().bankVerificationStatus()).isEqualTo("PENDING");

        profile.setBankCode("ACB");
        assertThat(service.allPayouts(0, 10).getContent().getFirst().bankVerificationStatus()).isEqualTo("UNVERIFIED");
    }

    @Test
    void secondPayoutOnSameDayDoesNotReserveAgain() {
        login("teacher");
        User instructor = new User();
        instructor.setId(7L);
        InstructorWallet wallet = new InstructorWallet();
        wallet.setId(3L);
        wallet.setAvailableAmount(new BigDecimal("150000"));
        TeacherVerification verified = new TeacherVerification();
        verified.setVerificationStatus("APPROVED");
        verified.setBankCode("VCB");
        verified.setBankAccountEncrypted("encrypted");
        verified.setAccountHolderName("Teacher");
        when(users.findOneByLogin("teacher")).thenReturn(Optional.of(instructor));
        when(teacherVerifications.findFirstByUserIdAndNationalIdHashIsNotNullOrderByIdDesc(7L)).thenReturn(Optional.of(verified));
        when(sensitiveDataCipher.decrypt("encrypted")).thenReturn("123456");
        when(wallets.lockByInstructorId(7L)).thenReturn(Optional.of(wallet));
        when(
            payouts.existsByWalletIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(eq(3L), any(Instant.class), any(Instant.class))
        ).thenReturn(true);

        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
            service.requestPayout(new FinanceDTOs.PayoutCreate(new BigDecimal("50000")))
        ).isInstanceOf(ResponseStatusException.class);
        assertThat(wallet.getAvailableAmount()).isEqualByComparingTo("150000");
        verify(payouts, never()).saveAndFlush(any(PayoutRequest.class));
        verifyNoInteractions(transactions);
    }

    @Test
    void rejectionRestoresReservedMoney() {
        login("admin");
        User admin = new User();
        admin.setId(1L);
        InstructorWallet wallet = new InstructorWallet();
        wallet.setId(3L);
        wallet.setAvailableAmount(new BigDecimal("100000"));
        PayoutRequest payout = payout(wallet, "PENDING");
        when(users.findOneByLogin("admin")).thenReturn(Optional.of(admin));
        when(payouts.lockById(5L)).thenReturn(Optional.of(payout));
        when(wallets.lockById(3L)).thenReturn(Optional.of(wallet));

        service.decidePayout(5L, new FinanceDTOs.Decision("REJECT", "Không hợp lệ"));

        assertThat(wallet.getAvailableAmount()).isEqualByComparingTo("150000");
        assertThat(payout.getStatus()).isEqualTo("REJECTED");
        verify(transactions).save(argThat(tx -> tx.getAmount().compareTo(new BigDecimal("50000")) == 0));
    }

    @Test
    void approvalDoesNotMarkTransferComplete() {
        login("admin");
        User admin = new User();
        admin.setId(1L);
        InstructorWallet wallet = new InstructorWallet();
        wallet.setAvailableAmount(new BigDecimal("100000"));
        PayoutRequest payout = payout(wallet, "PENDING");
        when(users.findOneByLogin("admin")).thenReturn(Optional.of(admin));
        when(payouts.lockById(5L)).thenReturn(Optional.of(payout));

        service.decidePayout(5L, new FinanceDTOs.Decision("APPROVE", null));

        assertThat(payout.getStatus()).isEqualTo("APPROVED");
        assertThat(payout.getTransferReference()).isNull();
        assertThat(wallet.getAvailableAmount()).isEqualByComparingTo("100000");
        verifyNoInteractions(transactions);
    }

    @Test
    void transferReferenceCannotBeReusedAndCompletionIsOnce() {
        login("admin");
        User admin = new User();
        admin.setId(1L);
        InstructorWallet wallet = new InstructorWallet();
        PayoutRequest payout = payout(wallet, "APPROVED");
        WalletTransaction reservation = new WalletTransaction();
        when(users.findOneByLogin("admin")).thenReturn(Optional.of(admin));
        when(payouts.lockById(5L)).thenReturn(Optional.of(payout));
        when(payouts.existsByTransferReferenceIgnoreCaseAndStatus("BANK123", "COMPLETED")).thenReturn(true, false);
        when(transactions.findByIdempotencyKey("payout:5:reserve")).thenReturn(Optional.of(reservation));

        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
            service.completePayout(5L, new FinanceDTOs.Transfer("BANK123"))
        ).isInstanceOf(ResponseStatusException.class);
        assertThat(payout.getStatus()).isEqualTo("APPROVED");

        service.completePayout(5L, new FinanceDTOs.Transfer("BANK123"));
        assertThat(payout.getStatus()).isEqualTo("COMPLETED");
        assertThat(payout.getTransferReference()).isEqualTo("BANK123");
        assertThat(reservation.getStatus()).isEqualTo("POSTED");
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
            service.completePayout(5L, new FinanceDTOs.Transfer("BANK123"))
        ).isInstanceOf(ResponseStatusException.class);
    }

    private static PayoutRequest payout(InstructorWallet wallet, String status) {
        User instructor = new User();
        instructor.setLogin("teacher");
        wallet.setInstructor(instructor);
        PayoutRequest payout = new PayoutRequest();
        payout.setId(5L);
        payout.setWallet(wallet);
        payout.setAmount(new BigDecimal("50000"));
        payout.setBankCode("VCB");
        payout.setBankAccount("123456");
        payout.setAccountHolderName("Teacher");
        payout.setStatus(status);
        return payout;
    }

    @Test
    void walletProcessingAmountIsIndependentOfHistoryPage() {
        login("teacher");
        User instructor = new User();
        instructor.setId(7L);
        when(users.findOneByLogin("teacher")).thenReturn(Optional.of(instructor));
        when(payouts.sumProcessingAmount(7L)).thenReturn(new BigDecimal("125000"));

        assertThat(service.wallet().processingPayoutAmount()).isEqualByComparingTo("125000");
        verifyNoInteractions(transactions);
    }

    @Test
    void instructorPayoutHistoryUsesOpaqueCursorAndStatusFilter() {
        login("teacher");
        User instructor = new User();
        instructor.setId(7L);
        when(users.findOneByLogin("teacher")).thenReturn(Optional.of(instructor));
        InstructorWallet wallet = new InstructorWallet();
        wallet.setInstructor(instructor);
        List<PayoutRequest> firstBatch = new java.util.ArrayList<>();
        for (long id = 20; id >= 10; id--) {
            PayoutRequest item = payout(wallet, "PENDING");
            item.setId(id);
            firstBatch.add(item);
        }
        when(payouts.findInstructorPage(eq(7L), eq(Long.MAX_VALUE), eq("PENDING"), eq(PageRequest.of(0, 11)))).thenReturn(firstBatch);
        when(payouts.findInstructorPage(eq(7L), eq(11L), eq("PENDING"), eq(PageRequest.of(0, 11)))).thenReturn(List.of());

        var first = service.payoutPage(null, "PENDING");
        assertThat(first.items()).hasSize(10);
        assertThat(first.nextCursor()).isNotBlank().doesNotContain("11");
        assertThat(service.payoutPage(first.nextCursor(), "PENDING").items()).isEmpty();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.payoutPage("bad-cursor", null)).isInstanceOf(
            ResponseStatusException.class
        );
    }

    @Test
    void instructorTransactionsSearchByTransactionOrOrderId() {
        login("teacher");
        User instructor = new User();
        instructor.setId(7L);
        when(users.findOneByLogin("teacher")).thenReturn(Optional.of(instructor));
        WalletTransaction transaction = new WalletTransaction();
        transaction.setId(123L);
        transaction.setType(TransactionType.SALE);
        transaction.setAmount(new BigDecimal("50000"));
        CourseOrder order = new CourseOrder();
        order.setId(123L);
        transaction.setOrder(order);
        when(
            transactions.findInstructorPage(
                eq(7L),
                eq(Long.MAX_VALUE),
                eq(List.of(TransactionType.SALE)),
                eq(""),
                eq(123L),
                eq(PageRequest.of(0, 11))
            )
        ).thenReturn(List.of(transaction));

        var result = service.transactionPage(null, "SALE", null, "#123");
        assertThat(result.items()).extracting(FinanceDTOs.TransactionView::id).containsExactly(123L);
        assertThat(result.nextCursor()).isNull();
    }

    @Test
    void refundUsesPaidAmountAndRejectsOtherBuyers() {
        login("parent");
        User buyer = new User();
        buyer.setId(8L);
        User student = new User();
        student.setId(9L);
        Course course = new Course();
        course.setId(10L);
        CourseOrder order = new CourseOrder();
        order.setId(12L);
        order.setBuyer(buyer);
        order.setStudent(student);
        order.setCourse(course);
        order.setStatus(com.lumi.domain.enumeration.OrderStatus.PAID);
        order.setPaidAt(Instant.now().minus(Duration.ofDays(2)));
        Payment payment = new Payment();
        payment.setAmount(new BigDecimal("900000"));
        when(users.findOneByLogin("parent")).thenReturn(Optional.of(buyer));
        when(orders.findForPaymentUpdate(12L)).thenReturn(Optional.of(order));
        CourseEnrollment enrollment = new CourseEnrollment();
        enrollment.setProgressPercent(new BigDecimal("19.99"));
        when(enrollments.findForLearningUpdate(9L, 10L)).thenReturn(Optional.of(enrollment));
        when(payments.findFirstByOrderIdAndStatusOrderByPaidAtDesc(12L, "SUCCESS")).thenReturn(Optional.of(payment));
        when(refunds.save(any(Refund.class))).thenAnswer(invocation -> {
            Refund refund = invocation.getArgument(0);
            refund.setId(4L);
            return refund;
        });

        var result = service.requestRefund(new FinanceDTOs.RefundCreate(12L, "Không phù hợp", "VCB", "123456", "Parent"));

        assertThat(result.amount()).isEqualByComparingTo("720000");
        assertThat(result.status()).isEqualTo("PENDING");
        assertThat(result.bankCode()).isEqualTo("VCB");
        assertThat(result.bankAccount()).isEqualTo("123456");
        assertThat(result.accountHolderName()).isEqualTo("Parent");
        verify(refunds).save(
            argThat(saved -> saved.getReason().contains("lumi-refund-details-v2") && saved.getReason().contains("123456"))
        );
        User another = new User();
        another.setId(10L);
        when(users.findOneByLogin("parent")).thenReturn(Optional.of(another));
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
            service.requestRefund(new FinanceDTOs.RefundCreate(12L, "Không phù hợp", "VCB", "123456", "Parent"))
        ).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void refundSubmissionRejectsProgressAtTwentyPercentOrMissing() {
        login("parent");
        User buyer = new User();
        buyer.setId(8L);
        CourseOrder order = paidOrder(12L, OrderStatus.PAID, Instant.now().minus(Duration.ofDays(1)));
        order.setBuyer(buyer);
        when(users.findOneByLogin("parent")).thenReturn(Optional.of(buyer));
        when(orders.findForPaymentUpdate(12L)).thenReturn(Optional.of(order));
        CourseEnrollment enrollment = new CourseEnrollment();
        enrollment.setProgressPercent(new BigDecimal("20.00"));
        when(enrollments.findForLearningUpdate(12L, 10L)).thenReturn(Optional.of(enrollment), Optional.empty());
        FinanceDTOs.RefundCreate request = new FinanceDTOs.RefundCreate(12L, "Không phù hợp", "VCB", "123456", "Parent");

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.requestRefund(request)).isInstanceOf(
            ResponseStatusException.class
        );
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.requestRefund(request)).isInstanceOf(
            ResponseStatusException.class
        );
        verifyNoInteractions(payments);
    }

    @Test
    void legacyRefundReasonRemainsReadable() {
        Refund refund = new Refund();
        refund.setReason("Lý do cũ");
        refund.setOrder(new CourseOrder());
        when(refunds.findAll(any(Pageable.class))).thenReturn(new PageImpl<>(List.of(refund)));

        var result = service.allRefunds(0, 10).getContent().getFirst();

        assertThat(result.reason()).isEqualTo("Lý do cũ");
        assertThat(result.bankCode()).isNull();
    }

    @Test
    void adminQueuesRequestOnlyTheSelectedPage() {
        when(payouts.findAll(any(Pageable.class))).thenReturn(new PageImpl<>(List.of(), PageRequest.of(1, 10), 11));
        when(refunds.findAll(any(Pageable.class))).thenReturn(new PageImpl<>(List.of(), PageRequest.of(2, 10), 21));

        assertThat(service.allPayouts(1, 10).getTotalElements()).isEqualTo(11);
        assertThat(service.allRefunds(2, 10).getTotalElements()).isEqualTo(21);
        verify(payouts).findAll(eq(PageRequest.of(1, 10, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")))));
        verify(refunds).findAll(eq(PageRequest.of(2, 10, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")))));
    }

    @Test
    void refundApprovalReversesInstructorShareAndRevokesAccessOnce() {
        login("admin");
        User admin = new User();
        admin.setId(1L);
        User student = new User();
        student.setId(9L);
        Course course = new Course();
        course.setId(10L);
        CourseOrder order = new CourseOrder();
        order.setId(12L);
        order.setStudent(student);
        order.setCourse(course);
        order.setStatus(com.lumi.domain.enumeration.OrderStatus.PAID);
        order.setInstructorAmount(new BigDecimal("720000"));
        order.setPlatformAmount(new BigDecimal("180000"));
        Refund refund = new Refund();
        refund.setId(4L);
        refund.setOrder(order);
        refund.setAmount(new BigDecimal("720000"));
        refund.setStatus("PENDING");
        InstructorWallet wallet = new InstructorWallet();
        wallet.setId(3L);
        wallet.setPendingAmount(new BigDecimal("720000"));
        wallet.setAvailableAmount(BigDecimal.ZERO);
        WalletTransaction sale = new WalletTransaction();
        sale.setWallet(wallet);
        sale.setStatus("PENDING");
        CourseEnrollment enrollment = new CourseEnrollment();
        enrollment.setStatus("ACTIVE");
        when(users.findOneByLogin("admin")).thenReturn(Optional.of(admin));
        when(refunds.lockById(4L)).thenReturn(Optional.of(refund));
        when(orders.findForPaymentUpdate(12L)).thenReturn(Optional.of(order));
        when(transactions.findByIdempotencyKey("sale:12")).thenReturn(Optional.of(sale));
        when(transactions.findByOrderIdAndType(12L, TransactionType.SALE)).thenReturn(Optional.of(sale));
        when(wallets.lockById(3L)).thenReturn(Optional.of(wallet));
        when(enrollments.findByStudentIdAndCourseId(9L, 10L)).thenReturn(Optional.of(enrollment));

        var result = service.decideRefund(4L, new FinanceDTOs.Decision("APPROVE", null));

        assertThat(result.status()).isEqualTo("APPROVED");
        assertThat(wallet.getPendingAmount()).isEqualByComparingTo("144000");
        assertThat(enrollment.getStatus()).isEqualTo("REVOKED");
        assertThat(order.getEntitlementStatus()).isEqualTo("REVOKED");
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
            service.decideRefund(4L, new FinanceDTOs.Decision("APPROVE", null))
        ).isInstanceOf(ResponseStatusException.class);
        verify(transactions, times(1)).save(
            argThat(tx -> tx.getType() == TransactionType.REFUND && tx.getAmount().compareTo(new BigDecimal("-576000")) == 0)
        );
    }

    @Test
    void refundOfGrossFeeOrderKeepsOnlyInstructorShareOfRetainedPrice() {
        login("admin");
        User admin = new User();
        admin.setId(1L);
        User student = new User();
        student.setId(9L);
        Course course = new Course();
        course.setId(10L);
        CourseOrder order = new CourseOrder();
        order.setId(12L);
        order.setStudent(student);
        order.setCourse(course);
        order.setStatus(OrderStatus.PAID);
        order.setFinalPrice(new BigDecimal("1000000"));
        order.setInstructorAmount(new BigDecimal("730000"));
        order.setPlatformAmount(new BigDecimal("200000"));
        order.setPricingSnapshot("{\"schemaVersion\":3,\"withheldTaxAmount\":70000}");
        Refund refund = new Refund();
        refund.setId(4L);
        refund.setOrder(order);
        refund.setAmount(new BigDecimal("800000"));
        refund.setStatus("PENDING");
        InstructorWallet wallet = new InstructorWallet();
        wallet.setId(3L);
        wallet.setPendingAmount(new BigDecimal("730000"));
        wallet.setAvailableAmount(BigDecimal.ZERO);
        WalletTransaction sale = new WalletTransaction();
        sale.setWallet(wallet);
        sale.setStatus("PENDING");
        CourseEnrollment enrollment = new CourseEnrollment();
        enrollment.setStatus("ACTIVE");
        when(users.findOneByLogin("admin")).thenReturn(Optional.of(admin));
        when(refunds.lockById(4L)).thenReturn(Optional.of(refund));
        when(orders.findForPaymentUpdate(12L)).thenReturn(Optional.of(order));
        when(transactions.findByIdempotencyKey("sale:12")).thenReturn(Optional.of(sale));
        when(transactions.findByOrderIdAndType(12L, TransactionType.SALE)).thenReturn(Optional.of(sale));
        when(wallets.lockById(3L)).thenReturn(Optional.of(wallet));
        when(enrollments.findByStudentIdAndCourseId(9L, 10L)).thenReturn(Optional.of(enrollment));

        service.decideRefund(4L, new FinanceDTOs.Decision("APPROVE", null));

        assertThat(wallet.getPendingAmount()).isEqualByComparingTo("146000");
        assertThat(refund.getReason()).contains("\"instructorTaxReversal\":56000", "\"platformFeeReversal\":160000");
        verify(transactions).save(
            argThat(tx -> tx.getType() == TransactionType.REFUND && tx.getAmount().compareTo(new BigDecimal("-584000")) == 0)
        );
    }

    @Test
    void recordsTaxRemittanceAndShowsItToInstructor() {
        login("admin");
        User admin = new User();
        admin.setId(1L);
        User instructor = new User();
        instructor.setId(7L);
        instructor.setLogin("teacher");
        Course course = new Course();
        course.setAuthor(instructor);
        CourseOrder order = new CourseOrder();
        order.setId(12L);
        order.setCourse(course);
        order.setStatus(OrderStatus.PAID);
        Instant paidAt = Instant.now().minus(Duration.ofDays(10));
        order.setCreatedAt(paidAt.minus(Duration.ofDays(1)));
        order.setPaidAt(paidAt);
        order.setFinalPrice(new BigDecimal("1000000"));
        order.setPlatformAmount(new BigDecimal("200000"));
        order.setPricingSnapshot("{\"schemaVersion\":3,\"vatAmount\":50000,\"pitAmount\":20000,\"instructorBeforeTaxAmount\":800000}");
        when(users.findOneByLogin("admin")).thenReturn(Optional.of(admin));
        when(orders.findForPaymentUpdate(12L)).thenReturn(Optional.of(order));

        order.setPaidAt(Instant.now().minus(Duration.ofDays(1)));
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
            service.recordTaxRemittance(
                12L,
                new FinanceDTOs.TaxRemittanceCreate(new BigDecimal("70000"), Instant.now(), "TAX-TOO-SOON", "Chung-tu")
            )
        ).isInstanceOf(ResponseStatusException.class);
        order.setPaidAt(paidAt);

        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
            service.recordTaxRemittance(
                12L,
                new FinanceDTOs.TaxRemittanceCreate(new BigDecimal("70000"), paidAt.minus(Duration.ofDays(2)), "TAX-EARLY", "Chung-tu")
            )
        ).isInstanceOf(ResponseStatusException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
            service.recordTaxRemittance(
                12L,
                new FinanceDTOs.TaxRemittanceCreate(new BigDecimal("70000"), Instant.now().plusSeconds(60), "TAX-FUTURE", "Chung-tu")
            )
        ).isInstanceOf(ResponseStatusException.class);

        var result = service.recordTaxRemittance(
            12L,
            new FinanceDTOs.TaxRemittanceCreate(new BigDecimal("70000"), paidAt.plus(Duration.ofDays(8)), "TAX-123", "Chung-tu-123")
        );

        assertThat(result.remittanceStatus()).isEqualTo("REMITTED");
        assertThat(result.remittedTax()).isEqualByComparingTo("70000");
        assertThat(order.getTaxRemittanceData()).contains("TAX-123", "Chung-tu-123");
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
            service.recordTaxRemittance(
                12L,
                new FinanceDTOs.TaxRemittanceCreate(new BigDecimal("70000"), paidAt.plus(Duration.ofDays(8)), "TAX-123", "Chung-tu-123")
            )
        ).isInstanceOf(ResponseStatusException.class);

        login("teacher");
        WalletTransaction sale = new WalletTransaction();
        sale.setType(TransactionType.SALE);
        sale.setOrder(order);
        when(users.findOneByLogin("teacher")).thenReturn(Optional.of(instructor));
        when(transactions.findByWalletInstructorIdOrderByOccurredAtDesc(7L)).thenReturn(List.of(sale));
        assertThat(service.taxRecords().getFirst().remittanceReference()).isEqualTo("TAX-123");

        Refund refund = new Refund();
        refund.setAmount(new BigDecimal("800000"));
        refund.setReason(
            "{\"format\":\"lumi-refund-details-v2\",\"settlement\":{\"instructorReversal\":584000,\"platformFeeReversal\":160000,\"platformVatReversal\":11852,\"instructorTaxReversal\":56000}}"
        );
        when(refunds.findFirstByOrderIdAndStatusInOrderByIdDesc(12L, List.of("APPROVED", "COMPLETED"))).thenReturn(Optional.of(refund));
        when(refunds.existsByOrderIdAndStatusIn(12L, List.of("PENDING", "APPROVED"))).thenReturn(true);
        assertThat(service.taxRecords().getFirst().remittanceStatus()).isEqualTo("REFUND_PENDING");
        when(refunds.existsByOrderIdAndStatusIn(12L, List.of("PENDING", "APPROVED"))).thenReturn(false);
        var afterRefund = service.taxRecords().getFirst();
        assertThat(afterRefund.remainingTax()).isEqualByComparingTo("14000");
        assertThat(afterRefund.remittanceStatus()).isEqualTo("ADJUSTMENT_REQUIRED");

        login("admin");
        order.setStatus(OrderStatus.REFUNDED);
        var adjusted = service.recordTaxRemittance(
            12L,
            new FinanceDTOs.TaxRemittanceCreate(new BigDecimal("-56000"), Instant.now(), "TAX-ADJ-123", "Dieu-chinh-123")
        );
        assertThat(adjusted.remittedTax()).isEqualByComparingTo("14000");
        assertThat(adjusted.remittanceStatus()).isEqualTo("REMITTED");
    }

    @Test
    void refundableOrdersArePaidWithinSevenDaysWithoutRefundRequest() {
        Instant now = Instant.now();
        CourseOrder recent = paidOrder(1L, OrderStatus.PAID, now.minus(Duration.ofDays(1)));
        CourseOrder requested = paidOrder(2L, OrderStatus.PAID, now.minus(Duration.ofDays(2)));
        CourseOrder tooOld = paidOrder(3L, OrderStatus.PAID, now.minus(Duration.ofDays(8)));
        CourseOrder refunded = paidOrder(4L, OrderStatus.REFUNDED, now.minus(Duration.ofDays(1)));
        CourseOrder atSevenDays = paidOrder(5L, OrderStatus.PAID, now.minus(Duration.ofDays(7)));
        CourseEnrollment underLimit = new CourseEnrollment();
        underLimit.setProgressPercent(new BigDecimal("19.99"));
        when(enrollments.findByStudentIdAndCourseId(1L, 10L)).thenReturn(Optional.of(underLimit));
        when(enrollments.findByStudentIdAndCourseId(2L, 10L)).thenReturn(Optional.of(underLimit));
        when(refunds.findOrderIdsWithStatus(List.of(1L, 2L), List.of("PENDING", "APPROVED", "COMPLETED"))).thenReturn(List.of(2L));

        assertThat(service.findRefundableOrderIds(List.of(recent, requested, tooOld, refunded, atSevenDays))).containsExactly(1L);
    }

    @Test
    void refundableOrdersExcludeTwentyPercentAndMissingProgress() {
        Instant now = Instant.now();
        CourseOrder atLimit = paidOrder(1L, OrderStatus.PAID, now.minus(Duration.ofDays(1)));
        CourseOrder unknown = paidOrder(2L, OrderStatus.PAID, now.minus(Duration.ofDays(1)));
        CourseOrder missing = paidOrder(3L, OrderStatus.PAID, now.minus(Duration.ofDays(1)));
        CourseEnrollment twentyPercent = new CourseEnrollment();
        twentyPercent.setProgressPercent(new BigDecimal("20.00"));
        when(enrollments.findByStudentIdAndCourseId(1L, 10L)).thenReturn(Optional.of(twentyPercent));
        when(enrollments.findByStudentIdAndCourseId(2L, 10L)).thenReturn(Optional.of(new CourseEnrollment()));

        assertThat(service.findRefundableOrderIds(List.of(atLimit, unknown, missing))).isEmpty();
        verifyNoInteractions(refunds);
    }

    @Test
    void refundableOrdersSkipQueryWhenNothingIsInWindow() {
        CourseOrder tooOld = paidOrder(3L, OrderStatus.PAID, Instant.now().minus(Duration.ofDays(8)));

        assertThat(service.findRefundableOrderIds(List.of(tooOld))).isEmpty();
        verifyNoInteractions(refunds);
    }

    @Test
    void eligibleRefundOrdersIncludeOnlyCurrentParentsUnrequestedCourseOrders() {
        login("parent");
        User parent = new User();
        parent.setId(7L);
        when(users.findOneByLogin("parent")).thenReturn(Optional.of(parent));
        CourseOrder eligible = paidOrder(123L, OrderStatus.PAID, Instant.now().minus(Duration.ofDays(1)));
        Course course = new Course();
        course.setId(10L);
        course.setTitle("Toán lớp 6");
        eligible.setCourse(course);
        CourseOrder requested = paidOrder(124L, OrderStatus.PAID, Instant.now().minus(Duration.ofDays(2)));
        requested.setCourse(course);
        CourseEnrollment enrollment = new CourseEnrollment();
        enrollment.setProgressPercent(BigDecimal.ZERO);
        when(enrollments.findByStudentIdAndCourseId(123L, 10L)).thenReturn(Optional.of(enrollment));
        when(enrollments.findByStudentIdAndCourseId(124L, 10L)).thenReturn(Optional.of(enrollment));
        when(
            orders.findByBuyerIdAndOrderTypeAndStatusAndPaidAtAfterOrderByPaidAtDesc(
                eq(7L),
                eq("COURSE"),
                eq(OrderStatus.PAID),
                any(Instant.class)
            )
        ).thenReturn(List.of(eligible, requested));
        when(refunds.findOrderIdsWithStatus(List.of(123L, 124L), List.of("PENDING", "APPROVED", "COMPLETED"))).thenReturn(List.of(124L));

        assertThat(service.eligibleRefundOrders()).containsExactly(new FinanceDTOs.RefundEligibleOrderView(123L, "Toán lớp 6"));
    }

    private static CourseOrder paidOrder(Long id, OrderStatus status, Instant paidAt) {
        CourseOrder order = new CourseOrder();
        order.setId(id);
        User student = new User();
        student.setId(id);
        Course course = new Course();
        course.setId(10L);
        order.setStudent(student);
        order.setCourse(course);
        order.setStatus(status);
        order.setPaidAt(paidAt);
        return order;
    }
}
