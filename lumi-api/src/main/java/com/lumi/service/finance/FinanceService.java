package com.lumi.service.finance;

import com.lumi.domain.*;
import com.lumi.domain.enumeration.OrderStatus;
import com.lumi.domain.enumeration.TransactionType;
import com.lumi.repository.*;
import com.lumi.security.SecurityUtils;
import com.lumi.security.SensitiveDataCipher;
import com.lumi.service.BankAccountLookupService;
import com.lumi.service.TeacherTaxVerificationService;
import com.lumi.service.finance.FinanceDTOs.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
public class FinanceService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final Duration HOLD = Duration.ofDays(7);
    private static final int INSTRUCTOR_LIST_PAGE_SIZE = 10;
    private static final String REFUND_DETAILS_FORMAT = "lumi-refund-details-v2";
    private static final List<String> BLOCKING_REFUND_STATUSES = List.of("PENDING", "APPROVED", "COMPLETED");
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private final UserRepository users;
    private final InstructorWalletRepository wallets;
    private final WalletTransactionRepository transactions;
    private final PayoutRequestRepository payouts;
    private final RefundRepository refunds;
    private final CourseOrderRepository orders;
    private final PaymentRepository payments;
    private final CourseEnrollmentRepository enrollments;
    private final AuditLogRepository audits;
    private final TeacherVerificationRepository teacherVerifications;
    private final SensitiveDataCipher sensitiveDataCipher;
    private final BankAccountLookupService bankAccountLookupService;

    private User currentUser() {
        String login = SecurityUtils.getCurrentUserLogin().orElseThrow(() -> error(HttpStatus.UNAUTHORIZED, "Cần đăng nhập"));
        return users.findOneByLogin(login).orElseThrow(() -> error(HttpStatus.UNAUTHORIZED, "Không tìm thấy tài khoản"));
    }

    private ResponseStatusException error(HttpStatus status, String message) {
        return new ResponseStatusException(status, message);
    }

    private BigDecimal money(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private void change(InstructorWallet wallet, BigDecimal pending, BigDecimal available) {
        BigDecimal nextPending = money(wallet.getPendingAmount()).add(pending);
        BigDecimal nextAvailable = money(wallet.getAvailableAmount()).add(available);
        if (nextPending.signum() < 0 || nextAvailable.signum() < 0) throw error(HttpStatus.CONFLICT, "Số dư ví không đủ");
        wallet.setPendingAmount(nextPending);
        wallet.setAvailableAmount(nextAvailable);
        wallet.setRowVersion((wallet.getRowVersion() == null ? 0 : wallet.getRowVersion()) + 1);
        wallets.save(wallet);
    }

    private WalletTransaction entry(
        InstructorWallet wallet,
        TransactionType type,
        BigDecimal amount,
        String status,
        String bucket,
        String key,
        Instant at,
        CourseOrder order,
        PayoutRequest payout,
        Refund refund
    ) {
        WalletTransaction tx = new WalletTransaction();
        tx.setWallet(wallet);
        tx.setType(type);
        tx.setAmount(amount);
        tx.setStatus(status);
        tx.setBalanceBucket(bucket);
        tx.setIdempotencyKey(key);
        tx.setOccurredAt(at);
        tx.setOrder(order);
        tx.setPayoutRequest(payout);
        tx.setRefund(refund);
        return transactions.save(tx);
    }

    @Transactional
    public void creditSale(CourseOrder order, Instant paidAt) {
        if (transactions.findByIdempotencyKey("sale:" + order.getId()).isPresent()) return;
        User instructor = order.getCourse().getAuthor();
        if (instructor == null || order.getInstructorAmount() == null || order.getInstructorAmount().signum() < 0) throw error(
            HttpStatus.CONFLICT,
            "Thiếu thông tin doanh thu giảng viên"
        );
        InstructorWallet wallet = wallets.lockByInstructorId(instructor.getId()).orElseGet(() -> {
            InstructorWallet created = new InstructorWallet();
            created.setInstructor(instructor);
            created.setPendingAmount(BigDecimal.ZERO);
            created.setAvailableAmount(BigDecimal.ZERO);
            created.setRowVersion(0L);
            return wallets.saveAndFlush(created);
        });
        change(wallet, order.getInstructorAmount(), BigDecimal.ZERO);
        entry(
            wallet,
            TransactionType.SALE,
            order.getInstructorAmount(),
            "PENDING",
            "PENDING",
            "sale:" + order.getId(),
            paidAt,
            order,
            null,
            null
        );
    }

    @Scheduled(fixedDelay = 300000)
    @Transactional
    public void releaseEligibleSales() {
        Instant now = Instant.now();
        for (Payment payment : payments.findUncreditedSePaySales(PageRequest.of(0, 100))) {
            creditSale(payment.getOrder(), payment.getPaidAt());
        }
        for (WalletTransaction sale : transactions.findByTypeAndStatusAndOccurredAtBefore(
            TransactionType.SALE,
            "PENDING",
            now.minus(HOLD)
        )) {
            InstructorWallet wallet = wallets.lockById(sale.getWallet().getId()).orElseThrow();
            if (refunds.existsByOrderIdAndStatusIn(sale.getOrder().getId(), List.of("PENDING", "APPROVED"))) continue;
            if (transactions.findByIdempotencyKey("release:" + sale.getId() + ":available").isPresent()) continue;
            BigDecimal reversed = transactions
                .findAllByOrderIdAndType(sale.getOrder().getId(), TransactionType.REFUND)
                .stream()
                .map(WalletTransaction::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .abs();
            BigDecimal releasable = sale.getAmount().subtract(reversed);
            if (releasable.signum() > 0) {
                change(wallet, releasable.negate(), releasable);
                entry(
                    wallet,
                    TransactionType.ADJUSTMENT,
                    releasable.negate(),
                    "POSTED",
                    "PENDING",
                    "release:" + sale.getId() + ":pending",
                    now,
                    sale.getOrder(),
                    null,
                    null
                );
                entry(
                    wallet,
                    TransactionType.ADJUSTMENT,
                    releasable,
                    "POSTED",
                    "AVAILABLE",
                    "release:" + sale.getId() + ":available",
                    now,
                    sale.getOrder(),
                    null,
                    null
                );
            }
            sale.setStatus("RELEASED");
        }
    }

    @Transactional(readOnly = true)
    public WalletView wallet() {
        Long instructorId = currentUser().getId();
        InstructorWallet wallet = wallets.findByInstructorId(instructorId).orElse(null);
        BigDecimal processing = payouts.sumProcessingAmount(instructorId);
        return wallet == null
            ? new WalletView(BigDecimal.ZERO, BigDecimal.ZERO, money(processing))
            : new WalletView(money(wallet.getPendingAmount()), money(wallet.getAvailableAmount()), money(processing));
    }

    private Long decodeCursor(String cursor) {
        if (cursor == null || cursor.isBlank()) return null;
        try {
            String decoded = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            if (!decoded.matches("v1:[1-9][0-9]*")) throw new IllegalArgumentException();
            return Long.valueOf(decoded.substring(3));
        } catch (IllegalArgumentException exception) {
            throw error(HttpStatus.BAD_REQUEST, "Cursor không hợp lệ");
        }
    }

    private Long beforeId(String cursor) {
        Long decoded = decodeCursor(cursor);
        return decoded == null ? Long.MAX_VALUE : decoded;
    }

    private String encodeCursor(Long id) {
        return Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(("v1:" + id).getBytes(StandardCharsets.UTF_8));
    }

    private <T, V> CursorPage<V> cursorPage(List<T> fetched, Function<T, Long> id, Function<T, V> view) {
        boolean hasMore = fetched.size() > INSTRUCTOR_LIST_PAGE_SIZE;
        List<T> page = fetched.subList(0, Math.min(fetched.size(), INSTRUCTOR_LIST_PAGE_SIZE));
        String nextCursor = hasMore ? encodeCursor(id.apply(page.getLast())) : null;
        return new CursorPage<>(page.stream().map(view).toList(), nextCursor);
    }

    private Long searchId(String search) {
        if (search == null || search.isBlank()) return null;
        String normalized = search.trim().replaceFirst("^#", "");
        if (!normalized.matches("[1-9][0-9]*")) return -1L;
        try {
            return Long.valueOf(normalized);
        } catch (NumberFormatException exception) {
            return -1L;
        }
    }

    @Transactional(readOnly = true)
    public CursorPage<TransactionView> transactionPage(String cursor, String type, String bucket, String search) {
        TransactionType transactionType = null;
        if (type != null && !type.isBlank()) {
            try {
                transactionType = TransactionType.valueOf(type);
            } catch (IllegalArgumentException exception) {
                throw error(HttpStatus.BAD_REQUEST, "Loại giao dịch không hợp lệ");
            }
        }
        if (bucket != null && !bucket.isBlank() && !List.of("PENDING", "AVAILABLE").contains(bucket)) {
            throw error(HttpStatus.BAD_REQUEST, "Khoản giao dịch không hợp lệ");
        }
        Long searchId = searchId(search);
        return cursorPage(
            transactions.findInstructorPage(
                currentUser().getId(),
                beforeId(cursor),
                transactionType == null ? Arrays.asList(TransactionType.values()) : List.of(transactionType),
                bucket == null ? "" : bucket,
                searchId == null ? -1L : searchId,
                PageRequest.of(0, INSTRUCTOR_LIST_PAGE_SIZE + 1)
            ),
            WalletTransaction::getId,
            this::transactionView
        );
    }

    private TransactionView transactionView(WalletTransaction transaction) {
        return new TransactionView(
            transaction.getId(),
            transaction.getType().name(),
            transaction.getAmount(),
            transaction.getStatus(),
            transaction.getBalanceBucket(),
            transaction.getOccurredAt(),
            transaction.getOrder() == null ? null : transaction.getOrder().getId()
        );
    }

    @Transactional(readOnly = true)
    public List<TransactionView> transactions() {
        return transactions
            .findByWalletInstructorIdOrderByOccurredAtDesc(currentUser().getId())
            .stream()
            .map(this::transactionView)
            .toList();
    }

    @Transactional(readOnly = true)
    public CursorPage<TaxRecordView> taxRecordPage(String cursor, String search) {
        Long orderId = searchId(search);
        return cursorPage(
            transactions.findInstructorTaxPage(
                currentUser().getId(),
                beforeId(cursor),
                orderId == null ? -1L : orderId,
                PageRequest.of(0, INSTRUCTOR_LIST_PAGE_SIZE + 1)
            ),
            WalletTransaction::getId,
            transaction -> taxRecord(transaction.getOrder())
        );
    }

    @Transactional(readOnly = true)
    public List<TaxRecordView> taxRecords() {
        return transactions
            .findByWalletInstructorIdOrderByOccurredAtDesc(currentUser().getId())
            .stream()
            .filter(t -> t.getType() == TransactionType.SALE && t.getOrder() != null && t.getOrder().getPricingSnapshot() != null)
            .map(t -> taxRecord(t.getOrder()))
            .toList();
    }

    @Transactional(readOnly = true)
    public Page<TaxRecordView> allTaxRecords(int page, int size) {
        return orders
            .findByOrderTypeAndStatusIn(
                "COURSE",
                List.of(OrderStatus.PAID, OrderStatus.REFUNDED),
                PageRequest.of(page, size, Sort.by(Sort.Order.desc("paidAt"), Sort.Order.desc("id")))
            )
            .map(this::taxRecord);
    }

    private record TaxRemittanceEntry(BigDecimal amount, Instant remittedAt, String reference, String documentReference) {}

    private record TaxRemittanceData(int schemaVersion, List<TaxRemittanceEntry> entries) {}

    private TaxRemittanceData remittanceData(CourseOrder order) {
        if (order.getTaxRemittanceData() == null) return new TaxRemittanceData(1, List.of());
        try {
            TaxRemittanceData data = MAPPER.readValue(order.getTaxRemittanceData(), TaxRemittanceData.class);
            if (data.schemaVersion() != 1 || data.entries() == null) throw error(HttpStatus.CONFLICT, "Dữ liệu nộp thuế không hợp lệ");
            return data;
        } catch (RuntimeException exception) {
            throw error(HttpStatus.CONFLICT, "Dữ liệu nộp thuế không hợp lệ");
        }
    }

    private TaxRecordView taxRecord(CourseOrder order) {
        var snapshot = MAPPER.readTree(order.getPricingSnapshot() == null ? "{}" : order.getPricingSnapshot());
        BigDecimal instructorVat = snapshotAmount(snapshot.get("vatAmount"));
        BigDecimal instructorPit = snapshotAmount(snapshot.get("pitAmount"));
        BigDecimal withheld = instructorVat.add(instructorPit);
        BigDecimal refunded = refunds
            .findFirstByOrderIdAndStatusInOrderByIdDesc(order.getId(), List.of("APPROVED", "COMPLETED"))
            .map(r -> {
                RefundSettlement settlement = refundDetails(r.getReason()).settlement();
                return settlement == null ? BigDecimal.ZERO : settlement.instructorTaxReversal();
            })
            .orElse(BigDecimal.ZERO);
        BigDecimal remaining = withheld.subtract(refunded);
        TaxRemittanceData data = remittanceData(order);
        BigDecimal remitted = data.entries().stream().map(TaxRemittanceEntry::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        TaxRemittanceEntry last = data.entries().isEmpty() ? null : data.entries().getLast();
        String status;
        if (snapshot.path("schemaVersion").asInt() < 3) status = "LEGACY_REVIEW";
        else if (refunds.existsByOrderIdAndStatusIn(order.getId(), List.of("PENDING", "APPROVED"))) status = "REFUND_PENDING";
        else if (withheld.signum() == 0) status = "NONE";
        else if (remitted.compareTo(remaining) > 0) status = "ADJUSTMENT_REQUIRED";
        else if (remitted.compareTo(remaining) == 0) status = "REMITTED";
        else if (
            order.getStatus() == OrderStatus.PAID &&
            order.getPaidAt() != null &&
            Instant.now().isBefore(order.getPaidAt().plus(7, ChronoUnit.DAYS))
        ) status = "WAITING_PERIOD";
        else status = remitted.signum() > 0 ? "PARTIAL" : "HELD";
        return new TaxRecordView(
            order.getId(),
            order.getCourse().getAuthor().getLogin(),
            order.getPaidAt(),
            order.getFinalPrice(),
            order.getPlatformAmount(),
            snapshot.get("instructorBeforeTaxAmount") == null ? null : snapshotAmount(snapshot.get("instructorBeforeTaxAmount")),
            instructorVat,
            instructorPit,
            withheld,
            refunded,
            remaining,
            remitted,
            status,
            last == null ? null : last.remittedAt(),
            last == null ? null : last.reference(),
            last == null ? null : last.documentReference()
        );
    }

    @Transactional
    public TaxRecordView recordTaxRemittance(Long orderId, TaxRemittanceCreate request) {
        User admin = currentUser();
        CourseOrder order = orders
            .findForPaymentUpdate(orderId)
            .orElseThrow(() -> error(HttpStatus.NOT_FOUND, "Không tìm thấy đơn khóa học"));
        if (order.getStatus() != OrderStatus.PAID && order.getStatus() != OrderStatus.REFUNDED) throw error(
            HttpStatus.CONFLICT,
            "Đơn chưa được thanh toán"
        );
        Instant earliestRemittance =
            order.getPaidAt() == null || (order.getCreatedAt() != null && order.getCreatedAt().isAfter(order.getPaidAt()))
                ? order.getCreatedAt()
                : order.getPaidAt();
        if (
            request.remittedAt() == null ||
            (earliestRemittance != null && request.remittedAt().isBefore(earliestRemittance)) ||
            request.remittedAt().isAfter(Instant.now())
        ) throw error(HttpStatus.BAD_REQUEST, "Ngày nộp phải từ khi đơn được thanh toán đến hiện tại");
        if (request.amount().signum() == 0 || request.amount().stripTrailingZeros().scale() > 0) throw error(
            HttpStatus.BAD_REQUEST,
            "Số tiền đối soát thuế phải là số nguyên khác 0"
        );
        TaxRecordView record = taxRecord(order);
        if (
            List.of("LEGACY_REVIEW", "REFUND_PENDING", "WAITING_PERIOD", "NONE", "REMITTED").contains(record.remittanceStatus())
        ) throw error(HttpStatus.CONFLICT, "Đơn chưa đủ điều kiện ghi nhận nộp thuế");
        TaxRemittanceData data = remittanceData(order);
        if (
            data
                .entries()
                .stream()
                .anyMatch(e -> e.reference().equalsIgnoreCase(request.reference().trim()))
        ) throw error(HttpStatus.CONFLICT, "Mã chứng từ đã được ghi cho đơn này");
        BigDecimal remitted = data.entries().stream().map(TaxRemittanceEntry::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal next = remitted.add(request.amount());
        if (
            ("ADJUSTMENT_REQUIRED".equals(record.remittanceStatus()) &&
                (request.amount().signum() >= 0 || next.compareTo(record.remainingTax()) < 0)) ||
            (!"ADJUSTMENT_REQUIRED".equals(record.remittanceStatus()) &&
                (request.amount().signum() <= 0 || next.compareTo(record.remainingTax()) > 0))
        ) throw error(HttpStatus.CONFLICT, "Số tiền giao dịch vượt phần thuế cần đối soát");
        List<TaxRemittanceEntry> entries = new java.util.ArrayList<>(data.entries());
        entries.add(
            new TaxRemittanceEntry(request.amount(), request.remittedAt(), request.reference().trim(), request.documentReference().trim())
        );
        order.setTaxRemittanceData(MAPPER.writeValueAsString(new TaxRemittanceData(1, entries)));
        order.setUpdatedAt(Instant.now());
        audit(admin, "INSTRUCTOR_TAX_REMITTANCE", "CourseOrder", orderId, request.reference().trim());
        return taxRecord(order);
    }

    private BigDecimal snapshotAmount(tools.jackson.databind.JsonNode node) {
        return node == null || !node.isNumber() ? BigDecimal.ZERO : node.decimalValue();
    }

    private PayoutView view(PayoutRequest p) {
        String qrImageUrl = bankAccountLookupService.buildVietQrImageUrl(p.getBankCode(), p.getBankAccount(), p.getAccountHolderName());
        if (qrImageUrl != null && p.getId() != null && p.getAmount() != null && p.getAmount().stripTrailingZeros().scale() <= 0) {
            String separator = qrImageUrl.contains("?") ? "&" : "?";
            qrImageUrl +=
                separator +
                "amount=" +
                p.getAmount().toBigIntegerExact() +
                "&addInfo=" +
                URLEncoder.encode("LUMIRUT" + p.getId(), StandardCharsets.UTF_8);
        }
        TeacherVerification bankProfile = teacherVerifications
            .findFirstByUserIdAndNationalIdHashIsNotNullOrderByIdDesc(p.getWallet().getInstructor().getId())
            .filter(profile -> p.getBankCode().equalsIgnoreCase(profile.getBankCode()))
            .filter(profile -> p.getAccountHolderName().equalsIgnoreCase(profile.getAccountHolderName()))
            .filter(profile -> profile.getBankAccountEncrypted() != null)
            .filter(profile -> p.getBankAccount().equals(sensitiveDataCipher.decrypt(profile.getBankAccountEncrypted())))
            .orElse(null);
        String bankVerificationStatus = TeacherTaxVerificationService.STATUS_UNVERIFIED;
        Instant bankVerifiedAt = null;
        if (bankProfile != null) {
            if (TeacherTaxVerificationService.STATUS_PENDING.equals(bankProfile.getVerificationStatus())) {
                bankVerificationStatus = TeacherTaxVerificationService.STATUS_PENDING;
            } else if (
                TeacherTaxVerificationService.STATUS_APPROVED.equals(bankProfile.getVerificationStatus()) &&
                bankProfile.getApprovedAt() != null &&
                !bankProfile.getApprovedAt().isAfter(p.getCreatedAt())
            ) {
                bankVerificationStatus = TeacherTaxVerificationService.STATUS_APPROVED;
                bankVerifiedAt = bankProfile.getApprovedAt();
            }
        }
        return new PayoutView(
            p.getId(),
            p.getWallet().getInstructor().getLogin(),
            p.getAmount(),
            p.getBankCode(),
            p.getBankAccount(),
            p.getAccountHolderName(),
            p.getStatus(),
            p.getCreatedAt(),
            p.getProcessedAt(),
            p.getRejectionReason(),
            p.getTransferReference(),
            qrImageUrl,
            bankVerifiedAt,
            bankVerificationStatus
        );
    }

    @Transactional(readOnly = true)
    public List<PayoutView> myPayouts() {
        return payouts.findByWalletInstructorIdOrderByCreatedAtDesc(currentUser().getId()).stream().map(this::view).toList();
    }

    @Transactional(readOnly = true)
    public CursorPage<PayoutView> payoutPage(String cursor, String status) {
        if (status != null && !status.isBlank() && !List.of("PENDING", "APPROVED", "COMPLETED", "REJECTED").contains(status)) {
            throw error(HttpStatus.BAD_REQUEST, "Trạng thái yêu cầu không hợp lệ");
        }
        return cursorPage(
            payouts.findInstructorPage(
                currentUser().getId(),
                beforeId(cursor),
                status == null ? "" : status,
                PageRequest.of(0, INSTRUCTOR_LIST_PAGE_SIZE + 1)
            ),
            PayoutRequest::getId,
            this::view
        );
    }

    @Transactional(readOnly = true)
    public Page<PayoutView> allPayouts(int page, int size) {
        return payouts.findAll(PageRequest.of(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")))).map(this::view);
    }

    @Transactional
    public PayoutView requestPayout(PayoutCreate request) {
        User actor = currentUser();
        TeacherVerification verified = teacherVerifications
            .findFirstByUserIdAndNationalIdHashIsNotNullOrderByIdDesc(actor.getId())
            .filter(profile -> TeacherTaxVerificationService.STATUS_APPROVED.equals(profile.getVerificationStatus()))
            .orElseThrow(() -> error(HttpStatus.BAD_REQUEST, "Cần có hồ sơ thuế và tài khoản ngân hàng đã được duyệt trước khi rút tiền"));
        String bankAccount = sensitiveDataCipher.decrypt(verified.getBankAccountEncrypted());
        if (
            verified.getBankCode() == null ||
            verified.getBankCode().isBlank() ||
            bankAccount == null ||
            !bankAccount.matches("\\d{6,25}") ||
            verified.getAccountHolderName() == null ||
            verified.getAccountHolderName().isBlank()
        ) throw error(HttpStatus.CONFLICT, "Hồ sơ ngân hàng đã duyệt chưa đầy đủ");
        InstructorWallet wallet = wallets
            .lockByInstructorId(actor.getId())
            .orElseThrow(() -> error(HttpStatus.BAD_REQUEST, "Chưa có số dư ví"));
        Instant now = Instant.now();
        ZonedDateTime start = now.atZone(ZONE).toLocalDate().atStartOfDay(ZONE);
        if (
            payouts.existsByWalletIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
                wallet.getId(),
                start.toInstant(),
                start.plusDays(1).toInstant()
            )
        ) throw error(HttpStatus.CONFLICT, "Đã gửi yêu cầu rút tiền hôm nay");
        if (request.amount().compareTo(money(wallet.getAvailableAmount())) > 0) throw error(
            HttpStatus.BAD_REQUEST,
            "Số dư khả dụng không đủ"
        );
        PayoutRequest payout = new PayoutRequest();
        payout.setWallet(wallet);
        payout.setAmount(request.amount());
        payout.setBankCode(verified.getBankCode().trim());
        payout.setBankAccount(bankAccount);
        payout.setAccountHolderName(verified.getAccountHolderName().trim());
        payout.setStatus("PENDING");
        payout.setCreatedAt(now);
        payout.setUpdatedAt(now);
        payouts.saveAndFlush(payout);
        change(wallet, BigDecimal.ZERO, request.amount().negate());
        entry(
            wallet,
            TransactionType.PAYOUT,
            request.amount().negate(),
            "RESERVED",
            "AVAILABLE",
            "payout:" + payout.getId() + ":reserve",
            now,
            null,
            payout,
            null
        );
        return view(payout);
    }

    private void audit(User actor, String action, String target, Long id, String detail) {
        AuditLog log = new AuditLog();
        log.setActor(actor);
        log.setAction(action);
        log.setTargetEntity(target);
        log.setTargetId(id.toString());
        log.setDetails(detail);
        log.setOccurredAt(Instant.now());
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            String ip = attributes.getRequest().getRemoteAddr();
            log.setIpAddress(ip == null ? null : ip.substring(0, Math.min(ip.length(), 50)));
            String agent = attributes.getRequest().getHeader("User-Agent");
            log.setDetails(
                "Device: " +
                    (agent == null ? "Unknown" : agent.substring(0, Math.min(agent.length(), 200))) +
                    "; Details: " +
                    (detail == null ? "" : detail)
            );
        }
        audits.save(log);
    }

    @Transactional
    public PayoutView decidePayout(Long id, Decision decision) {
        User admin = currentUser();
        PayoutRequest payout = payouts.lockById(id).orElseThrow(() -> error(HttpStatus.NOT_FOUND, "Không tìm thấy yêu cầu"));
        if (!"PENDING".equals(payout.getStatus())) throw error(HttpStatus.CONFLICT, "Yêu cầu đã được xử lý");
        Instant now = Instant.now();
        if ("APPROVE".equals(decision.action())) {
            payout.setStatus("APPROVED");
        } else if ("REJECT".equals(decision.action()) && decision.reason() != null && !decision.reason().isBlank()) {
            InstructorWallet wallet = wallets.lockById(payout.getWallet().getId()).orElseThrow();
            payout.setStatus("REJECTED");
            payout.setRejectionReason(decision.reason().trim());
            change(wallet, BigDecimal.ZERO, payout.getAmount());
            entry(
                wallet,
                TransactionType.ADJUSTMENT,
                payout.getAmount(),
                "POSTED",
                "AVAILABLE",
                "payout:" + id + ":restore",
                now,
                null,
                payout,
                null
            );
        } else throw error(HttpStatus.BAD_REQUEST, "Quyết định không hợp lệ");
        payout.setProcessedBy(admin);
        payout.setProcessedAt(now);
        payout.setUpdatedAt(now);
        audit(admin, "PAYOUT_" + payout.getStatus(), "PayoutRequest", id, decision.reason());
        return view(payout);
    }

    @Transactional
    public PayoutView completePayout(Long id, Transfer transfer) {
        User admin = currentUser();
        PayoutRequest payout = payouts.lockById(id).orElseThrow(() -> error(HttpStatus.NOT_FOUND, "Không tìm thấy yêu cầu"));
        if (!"APPROVED".equals(payout.getStatus())) throw error(HttpStatus.CONFLICT, "Yêu cầu chưa được duyệt hoặc đã hoàn tất");
        String reference = transfer.reference().trim();
        if (payouts.existsByTransferReferenceIgnoreCaseAndStatus(reference, "COMPLETED")) throw error(
            HttpStatus.CONFLICT,
            "Mã giao dịch đã được dùng cho yêu cầu rút tiền khác"
        );
        payout.setStatus("COMPLETED");
        payout.setTransferReference(reference);
        payout.setUpdatedAt(Instant.now());
        transactions.findByIdempotencyKey("payout:" + id + ":reserve").ifPresent(t -> t.setStatus("POSTED"));
        audit(admin, "PAYOUT_COMPLETED", "PayoutRequest", id, transfer.reference());
        return view(payout);
    }

    private record RefundSettlement(
        BigDecimal instructorReversal,
        BigDecimal platformFeeReversal,
        BigDecimal platformVatReversal,
        BigDecimal instructorTaxReversal
    ) {}

    private record RefundDetails(
        String format,
        String reason,
        String bankCode,
        String bankAccount,
        String accountHolderName,
        RefundSettlement settlement
    ) {}

    private RefundDetails refundDetails(String stored) {
        if (stored != null && stored.startsWith("{")) {
            try {
                RefundDetails details = MAPPER.readValue(stored, RefundDetails.class);
                if (REFUND_DETAILS_FORMAT.equals(details.format()) || "lumi-refund-details-v1".equals(details.format())) return details;
            } catch (RuntimeException ignored) {}
        }
        return new RefundDetails(null, stored, null, null, null, null);
    }

    private RefundView view(Refund r) {
        RefundDetails details = refundDetails(r.getReason());
        return new RefundView(
            r.getId(),
            r.getOrder().getId(),
            r.getOrder().getBuyer() == null ? null : r.getOrder().getBuyer().getLogin(),
            r.getAmount(),
            details.reason(),
            details.bankCode(),
            details.bankAccount(),
            details.accountHolderName(),
            r.getStatus(),
            r.getCreatedAt(),
            r.getProcessedAt(),
            r.getReviewNote(),
            r.getRefundReference(),
            details.settlement() == null ? null : details.settlement().instructorReversal(),
            details.settlement() == null ? null : details.settlement().platformFeeReversal(),
            details.settlement() == null ? null : details.settlement().platformVatReversal(),
            details.settlement() == null ? null : details.settlement().instructorTaxReversal()
        );
    }

    @Transactional(readOnly = true)
    public List<RefundView> myRefunds() {
        return refunds.findByOrderBuyerIdOrderByCreatedAtDesc(currentUser().getId()).stream().map(this::view).toList();
    }

    @Transactional(readOnly = true)
    public List<RefundEligibleOrderView> eligibleRefundOrders() {
        List<CourseOrder> candidates = orders.findByBuyerIdAndOrderTypeAndStatusAndPaidAtAfterOrderByPaidAtDesc(
            currentUser().getId(),
            "COURSE",
            OrderStatus.PAID,
            Instant.now().minus(HOLD)
        );
        Set<Long> refundableIds = findRefundableOrderIds(candidates);
        return candidates
            .stream()
            .filter(order -> refundableIds.contains(order.getId()))
            .map(order -> new RefundEligibleOrderView(order.getId(), order.getCourse().getTitle()))
            .toList();
    }

    @Transactional(readOnly = true)
    public Page<RefundView> allRefunds(int page, int size) {
        return refunds.findAll(PageRequest.of(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")))).map(this::view);
    }

    @Transactional(readOnly = true)
    public Set<Long> findRefundableOrderIds(List<CourseOrder> candidates) {
        Instant now = Instant.now();
        List<Long> inWindow = candidates
            .stream()
            .filter(order -> isInRefundWindow(order, now))
            .filter(order ->
                enrollments
                    .findByStudentIdAndCourseId(order.getStudent().getId(), order.getCourse().getId())
                    .map(this::isUnderRefundProgressLimit)
                    .orElse(false)
            )
            .map(CourseOrder::getId)
            .toList();
        if (inWindow.isEmpty()) return Set.of();
        Set<Long> refundable = new HashSet<>(inWindow);
        refundable.removeAll(refunds.findOrderIdsWithStatus(inWindow, BLOCKING_REFUND_STATUSES));
        return refundable;
    }

    private boolean isInRefundWindow(CourseOrder order, Instant now) {
        return order.getStatus() == OrderStatus.PAID && order.getPaidAt() != null && now.isBefore(order.getPaidAt().plus(HOLD));
    }

    private boolean isUnderRefundProgressLimit(CourseEnrollment enrollment) {
        return (
            enrollment.getProgressPercent() != null &&
            enrollment.getProgressPercent().signum() >= 0 &&
            enrollment.getProgressPercent().compareTo(new BigDecimal("20")) < 0
        );
    }

    @Transactional
    public RefundView requestRefund(RefundCreate request) {
        User buyer = currentUser();
        CourseOrder order = orders
            .findForPaymentUpdate(request.orderId())
            .orElseThrow(() -> error(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng"));
        if (order.getBuyer() == null || !buyer.getId().equals(order.getBuyer().getId())) throw error(
            HttpStatus.NOT_FOUND,
            "Không tìm thấy đơn hàng"
        );
        Instant now = Instant.now();
        if (!isInRefundWindow(order, now)) throw error(HttpStatus.BAD_REQUEST, "Đơn hàng không đủ điều kiện hoàn tiền");
        CourseEnrollment enrollment = enrollments
            .findForLearningUpdate(order.getStudent().getId(), order.getCourse().getId())
            .orElseThrow(() -> error(HttpStatus.BAD_REQUEST, "Không tìm thấy tiến độ học của khóa học"));
        if (!isUnderRefundProgressLimit(enrollment)) throw error(
            HttpStatus.BAD_REQUEST,
            "Học sinh đã học từ 20% khóa học trở lên hoặc chưa có dữ liệu tiến độ"
        );
        if (refunds.existsByOrderIdAndStatusIn(order.getId(), BLOCKING_REFUND_STATUSES)) throw error(
            HttpStatus.CONFLICT,
            "Đơn hàng đã có yêu cầu hoàn tiền"
        );
        Payment payment = payments
            .findFirstByOrderIdAndStatusOrderByPaidAtDesc(order.getId(), "SUCCESS")
            .orElseThrow(() -> error(HttpStatus.BAD_REQUEST, "Không tìm thấy thanh toán thành công"));
        Refund refund = new Refund();
        refund.setOrder(order);
        refund.setPayment(payment);
        refund.setAmount(payment.getAmount().multiply(new BigDecimal("0.80")).setScale(0, RoundingMode.HALF_UP));
        refund.setReason(
            MAPPER.writeValueAsString(
                new RefundDetails(
                    REFUND_DETAILS_FORMAT,
                    request.reason().trim(),
                    request.bankCode().trim(),
                    request.bankAccount().trim(),
                    request.accountHolderName().trim(),
                    null
                )
            )
        );
        refund.setStatus("PENDING");
        refund.setCreatedAt(now);
        return view(refunds.save(refund));
    }

    @Transactional
    public RefundView decideRefund(Long id, Decision decision) {
        User admin = currentUser();
        Refund refund = refunds.lockById(id).orElseThrow(() -> error(HttpStatus.NOT_FOUND, "Không tìm thấy yêu cầu"));
        if (!"PENDING".equals(refund.getStatus())) throw error(HttpStatus.CONFLICT, "Yêu cầu đã được xử lý");
        Instant now = Instant.now();
        if ("APPROVE".equals(decision.action())) {
            CourseOrder order = orders.findForPaymentUpdate(refund.getOrder().getId()).orElseThrow();
            if (order.getStatus() != OrderStatus.PAID) throw error(HttpStatus.CONFLICT, "Đơn hàng không còn hợp lệ");
            if (transactions.findByIdempotencyKey("sale:" + order.getId()).isEmpty()) {
                creditSale(order, order.getPaidAt());
            }
            WalletTransaction sale = transactions
                .findByOrderIdAndType(order.getId(), TransactionType.SALE)
                .orElseThrow(() -> error(HttpStatus.CONFLICT, "Chưa ghi nhận doanh thu ví"));
            InstructorWallet wallet = wallets.lockById(sale.getWallet().getId()).orElseThrow();
            BigDecimal allocated = money(order.getInstructorAmount()).add(money(order.getPlatformAmount()));
            if (allocated.signum() <= 0) throw error(HttpStatus.CONFLICT, "Thiếu phân bổ doanh thu của đơn hàng");
            boolean grossFeeOrder =
                order.getPricingSnapshot() != null && MAPPER.readTree(order.getPricingSnapshot()).path("schemaVersion").asInt() >= 3;
            BigDecimal reversal = grossFeeOrder
                ? refund.getAmount().multiply(order.getInstructorAmount()).divide(order.getFinalPrice(), 2, RoundingMode.HALF_UP)
                : refund.getAmount().multiply(order.getInstructorAmount()).divide(allocated, 2, RoundingMode.HALF_UP);
            var snapshot = MAPPER.readTree(order.getPricingSnapshot() == null ? "{}" : order.getPricingSnapshot());
            BigDecimal taxReversal = grossFeeOrder
                ? refund
                      .getAmount()
                      .multiply(snapshotAmount(snapshot.get("withheldTaxAmount")))
                      .divide(order.getFinalPrice(), 0, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
            BigDecimal feeReversal = refund.getAmount().subtract(reversal).subtract(taxReversal);
            BigDecimal feeVatReversal = grossFeeOrder
                ? refund
                      .getAmount()
                      .multiply(snapshotAmount(snapshot.get("serviceFeeVatAmount")))
                      .divide(order.getFinalPrice(), 0, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
            RefundDetails details = refundDetails(refund.getReason());
            refund.setReason(
                MAPPER.writeValueAsString(
                    new RefundDetails(
                        REFUND_DETAILS_FORMAT,
                        details.reason(),
                        details.bankCode(),
                        details.bankAccount(),
                        details.accountHolderName(),
                        new RefundSettlement(reversal, feeReversal, feeVatReversal, taxReversal)
                    )
                )
            );
            boolean released = "RELEASED".equals(sale.getStatus());
            change(wallet, released ? BigDecimal.ZERO : reversal.negate(), released ? reversal.negate() : BigDecimal.ZERO);
            entry(
                wallet,
                TransactionType.REFUND,
                reversal.negate(),
                "POSTED",
                released ? "AVAILABLE" : "PENDING",
                "refund:" + id + ":reversal",
                now,
                order,
                null,
                refund
            );
            CourseEnrollment enrollment = enrollments
                .findByStudentIdAndCourseId(order.getStudent().getId(), order.getCourse().getId())
                .orElseThrow(() -> error(HttpStatus.CONFLICT, "Không tìm thấy quyền học"));
            enrollment.setStatus("REVOKED");
            enrollment.setUpdatedAt(now);
            order.setEntitlementStatus("REVOKED");
            order.setUpdatedAt(now);
            refund.setAccessRevokedAt(now);
            refund.setStatus("APPROVED");
        } else if ("REJECT".equals(decision.action()) && decision.reason() != null && !decision.reason().isBlank()) {
            refund.setStatus("REJECTED");
            refund.setReviewNote(decision.reason().trim());
        } else throw error(HttpStatus.BAD_REQUEST, "Quyết định không hợp lệ");
        refund.setProcessedBy(admin);
        refund.setProcessedAt(now);
        audit(admin, "REFUND_" + refund.getStatus(), "Refund", id, decision.reason());
        return view(refund);
    }

    @Transactional
    public RefundView completeRefund(Long id, Transfer transfer) {
        User admin = currentUser();
        Refund refund = refunds.lockById(id).orElseThrow(() -> error(HttpStatus.NOT_FOUND, "Không tìm thấy yêu cầu"));
        if (!"APPROVED".equals(refund.getStatus())) throw error(HttpStatus.CONFLICT, "Yêu cầu chưa được duyệt hoặc đã hoàn tất");
        refund.setStatus("COMPLETED");
        refund.setRefundReference(transfer.reference().trim());
        CourseOrder order = orders.findForPaymentUpdate(refund.getOrder().getId()).orElseThrow();
        order.setStatus(OrderStatus.REFUNDED);
        order.setUpdatedAt(Instant.now());
        audit(admin, "REFUND_COMPLETED", "Refund", id, transfer.reference());
        return view(refund);
    }
}
