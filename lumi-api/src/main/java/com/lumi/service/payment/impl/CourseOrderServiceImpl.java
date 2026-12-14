package com.lumi.service.payment.impl;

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
import com.lumi.service.dto.CourseOrderDetailDTO;
import com.lumi.service.dto.CourseOrderHistoryDTO;
import com.lumi.service.dto.CourseOrderPaymentInfoDTO;
import com.lumi.service.dto.CreateCourseOrderRequestDTO;
import com.lumi.service.dto.CreateCourseOrderResponseDTO;
import com.lumi.service.dto.PaymentInfoDTO;
import com.lumi.service.finance.FinanceService;
import com.lumi.service.payment.CourseOrderService;
import com.lumi.service.payment.ParentPurchaseAccessService;
import com.lumi.service.payment.SePayQrService;
import com.lumi.service.payment.SePayQrService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class CourseOrderServiceImpl implements CourseOrderService {

    private static final String ORDER_TYPE = "COURSE";
    private static final int HISTORY_PAGE_SIZE = 20;
    private static final List<OrderStatus> HISTORY_STATUSES = List.of(OrderStatus.PAID, OrderStatus.REFUNDED);

    CourseOrderRepository orderRepository;
    CourseRepository courseRepository;
    ParentPurchaseAccessService purchaseAccessService;
    CourseService courseService;
    ObjectMapper objectMapper;
    SePayQrService sePayQrService;
    CourseEnrollmentRepository enrollmentRepository;
    FinanceService financeService;
    CourseCommissionService courseCommissionService;

    @Override
    @Transactional
    @PreAuthorize("hasRole('PARENT')")
    public CourseOrderDetailDTO getOrderDetail(Long orderId) {
        User parent = purchaseAccessService.getCurrentActiveParent();
        CourseOrder order = getOwnedOrder(orderId, parent.getId());

        Instant now = Instant.now();
        order = expireOrderIfNecessary(order, parent.getId(), now);

        // Chủ đơn vẫn được xem thông tin đơn cũ khi liên kết với con đã thu hồi.
        return toOrderDetail(order, now);
    }

    @Override
    @Transactional
    @PreAuthorize("hasRole('PARENT')")
    public CourseOrderPaymentInfoDTO getPaymentInfo(Long orderId) {
        User parent = purchaseAccessService.getCurrentActiveParent();
        CourseOrder order = getOwnedOrder(orderId, parent.getId());

        Instant now = Instant.now();
        order = expireOrderIfNecessary(order, parent.getId(), now);
        if (!isPaymentRequired(order, now)) {
            return toPaymentInfoResponse(order, null, now);
        }

        // Xem được đơn không đồng nghĩa với còn quyền tiếp tục thanh toán cho con.
        purchaseAccessService.validateForCheckout(order.getStudent().getId());
        if (
            enrollmentRepository.existsByStudentIdAndCourseId(order.getStudent().getId(), order.getCourse().getId()) ||
            !orderRepository
                .findByStudentIdAndCourseIdAndOrderTypeAndStatus(
                    order.getStudent().getId(),
                    order.getCourse().getId(),
                    ORDER_TYPE,
                    OrderStatus.PAID
                )
                .isEmpty()
        ) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Học sinh đã có quyền học hoặc đơn đã thanh toán cho khóa học này.");
        }
        PaymentInfoDTO paymentInfo = sePayQrService.buildPaymentInfo(order.getId(), order.getFinalPrice());

        return toPaymentInfoResponse(order, paymentInfo, now);
    }

    @Override
    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('PARENT')")
    public CourseOrderHistoryDTO getMyOrders(int page) {
        if (page < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Trang không hợp lệ.");
        }
        User parent = purchaseAccessService.getCurrentActiveParent();

        // GB-32: cố định 20 đơn/trang, đơn thanh toán gần nhất lên đầu; client không tự chọn size/sort.
        // Chỉ lấy đơn đã có tiền đi qua; lọc ngay trong truy vấn để phân trang và tổng số đơn đúng.
        var pageable = PageRequest.of(page, HISTORY_PAGE_SIZE, Sort.by(Sort.Order.desc("paidAt"), Sort.Order.desc("id")));
        Page<CourseOrder> orders = orderRepository.findByBuyerIdAndOrderTypeAndStatusIn(
            parent.getId(),
            ORDER_TYPE,
            HISTORY_STATUSES,
            pageable
        );
        Set<Long> refundableIds = financeService.findRefundableOrderIds(orders.getContent());

        return CourseOrderHistoryDTO.builder()
            .content(
                orders
                    .getContent()
                    .stream()
                    .map(order -> toHistoryItem(order, refundableIds.contains(order.getId())))
                    .toList()
            )
            .page(orders.getNumber())
            .size(orders.getSize())
            .totalElements(orders.getTotalElements())
            .totalPages(orders.getTotalPages())
            .build();
    }

    private CourseOrderHistoryDTO.OrderItem toHistoryItem(CourseOrder order, boolean refundable) {
        return CourseOrderHistoryDTO.OrderItem.builder()
            .orderId(order.getId())
            .orderCode("LUMI" + order.getId())
            .courseId(order.getCourse().getId())
            .courseTitle(order.getCourse().getTitle())
            .studentName(UserNames.fullName(order.getStudent()))
            .finalPrice(order.getFinalPrice())
            .status(order.getStatus())
            .paidAt(order.getPaidAt())
            .refundable(refundable)
            .build();
    }

    private CourseOrder getOwnedOrder(Long orderId, Long buyerId) {
        if (orderId == null || orderId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã đơn hàng không hợp lệ.");
        }
        return orderRepository
            .findByIdAndBuyerIdAndOrderType(orderId, buyerId, ORDER_TYPE)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng."));
    }

    private CourseOrder expireOrderIfNecessary(CourseOrder order, Long buyerId, Instant now) {
        if (order.getStatus() != OrderStatus.PENDING || order.getExpiresAt() == null || order.getExpiresAt().isAfter(now)) {
            return order;
        }

        // UPDATE có điều kiện: không ghi đè PAID nếu trạng thái vừa được cập nhật.
        orderRepository.expirePendingOrder(order.getId(), buyerId, now);
        return getOwnedOrder(order.getId(), buyerId);
    }

    private boolean isPaymentRequired(CourseOrder order, Instant now) {
        return order.getStatus() == OrderStatus.PENDING && order.getExpiresAt() != null && order.getExpiresAt().isAfter(now);
    }

    private CourseOrderDetailDTO toOrderDetail(CourseOrder order, Instant now) {
        CreateCourseOrderResponseDTO savedOrder = toResponse(order, now);
        return CourseOrderDetailDTO.builder()
            .orderId(savedOrder.getOrderId())
            .buyerId(savedOrder.getBuyerId())
            .studentId(savedOrder.getStudentId())
            .courseId(savedOrder.getCourseId())
            .status(savedOrder.getStatus())
            .originalPrice(savedOrder.getOriginalPrice())
            .taxAmount(savedOrder.getTaxAmount())
            .finalPrice(savedOrder.getFinalPrice())
            .accessDurationValue(savedOrder.getAccessDurationValue())
            .accessDurationUnit(savedOrder.getAccessDurationUnit())
            .paymentRequired(savedOrder.isPaymentRequired())
            .createdAt(savedOrder.getCreatedAt())
            .expiresAt(savedOrder.getExpiresAt())
            .paidAt(order.getPaidAt())
            .serverTime(now)
            .build();
    }

    private CourseOrderPaymentInfoDTO toPaymentInfoResponse(CourseOrder order, PaymentInfoDTO paymentInfo, Instant now) {
        return CourseOrderPaymentInfoDTO.builder()
            .orderId(order.getId())
            .status(order.getStatus())
            .paymentRequired(isPaymentRequired(order, now))
            .expiresAt(order.getExpiresAt())
            .serverTime(now)
            .paymentInfo(paymentInfo)
            .build();
    }

    @Override
    @Transactional
    @PreAuthorize("hasRole('PARENT')")
    public CreateCourseOrderResponseDTO createOrder(CreateCourseOrderRequestDTO req, UUID idempotencyKey) {
        if (
            req == null ||
            req.getCourseId() == null ||
            req.getCourseId() <= 0 ||
            req.getStudentId() == null ||
            req.getStudentId() <= 0 ||
            idempotencyKey == null
        ) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thông tin tạo đơn không hợp lệ.");
        }

        var access = purchaseAccessService.validateAndLockForOrder(req.getStudentId());
        User buyer = access.getParent();
        User student = access.getStudent();

        String key = "parent-course-order:" + buyer.getId() + ":" + idempotencyKey;
        Instant now = Instant.now();
        CourseOrder existing = orderRepository.findByIdempotencyKey(key).orElse(null);
        if (existing != null) {
            if (
                existing.getBuyer() == null ||
                !existing.getBuyer().getId().equals(buyer.getId()) ||
                !existing.getStudent().getId().equals(student.getId()) ||
                existing.getCourse() == null ||
                !existing.getCourse().getId().equals(req.getCourseId()) ||
                !ORDER_TYPE.equals(existing.getOrderType()) ||
                existing.getFinalPrice() == null ||
                existing.getFinalPrice().signum() <= 0
            ) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Mã chống trùng không phù hợp với yêu cầu này.");
            }
            if (existing.getStatus() == OrderStatus.PENDING && existing.getExpiresAt() != null && !existing.getExpiresAt().isAfter(now)) {
                existing.setStatus(OrderStatus.EXPIRED);
                existing.setUpdatedAt(now);
                orderRepository.save(existing);
            }
            return toResponse(existing, Instant.now());
        }

        // Reuse the existing course write lock to freeze price and duration until commit.
        Course course = courseRepository
            .findForBuilderUpdate(req.getCourseId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy khóa học."));
        CourseCheckoutDTO checkout = courseService.getCheckout(course.getId(), student.getId());
        if (!checkout.isCanPurchase()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, checkout.getPurchaseBlockReason());
        }
        if (checkout.getFinalPrice() == null || checkout.getFinalPrice().signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "API này chỉ hỗ trợ đăng ký khóa học có phí.");
        }

        var paidOrders = orderRepository.findByStudentIdAndCourseIdAndOrderTypeAndStatus(
            student.getId(),
            course.getId(),
            ORDER_TYPE,
            OrderStatus.PAID
        );
        if (!paidOrders.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Khóa học đã có đơn thanh toán thành công.");
        }

        now = Instant.now();
        var pendingOrders = orderRepository.findByStudentIdAndCourseIdAndOrderTypeAndStatus(
            student.getId(),
            course.getId(),
            ORDER_TYPE,
            OrderStatus.PENDING
        );
        for (CourseOrder pending : pendingOrders) {
            if (pending.getExpiresAt() == null || pending.getExpiresAt().isAfter(now)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Học sinh đã có đơn thanh toán đang chờ cho khóa học này.");
            }
            pending.setStatus(OrderStatus.EXPIRED);
            pending.setUpdatedAt(now);
            orderRepository.save(pending);
        }

        CourseOrder order = buildOrder(buyer, student, course, checkout, key, now);
        return toResponse(orderRepository.saveAndFlush(order), Instant.now());
    }

    private CourseOrder buildOrder(User buyer, User student, Course course, CourseCheckoutDTO checkout, String key, Instant now) {
        BigDecimal price = checkout.getOriginalPrice();
        BigDecimal lumiPercent = courseCommissionService.getLumiPercent();
        var taxRates = courseCommissionService.getTaxRates();
        BigDecimal instructorPercent = courseCommissionService.getInstructorPercent(lumiPercent);
        BigDecimal instructorVatRate = taxRates.instructorVatPercent().movePointLeft(2);
        BigDecimal instructorPitRate = taxRates.instructorPitPercent().movePointLeft(2);
        BigDecimal serviceFeeVatRate = taxRates.lumiVatPercent().movePointLeft(2);
        BigDecimal platformAmount = price.multiply(lumiPercent).divide(new BigDecimal("100"), 0, java.math.RoundingMode.HALF_UP);
        BigDecimal platformRevenue = platformAmount.divide(BigDecimal.ONE.add(serviceFeeVatRate), 0, java.math.RoundingMode.HALF_UP);
        BigDecimal platformVatAmount = platformAmount.subtract(platformRevenue);
        BigDecimal instructorBeforeTaxAmount = price.subtract(platformAmount);
        BigDecimal vatAmount = price.multiply(instructorVatRate).setScale(0, java.math.RoundingMode.HALF_UP);
        BigDecimal pitAmount = price.multiply(instructorPitRate).setScale(0, java.math.RoundingMode.HALF_UP);
        BigDecimal withheldTaxAmount = vatAmount.add(pitAmount);
        BigDecimal instructorAmount = instructorBeforeTaxAmount.subtract(withheldTaxAmount);
        if (instructorAmount.signum() < 0) throw new ResponseStatusException(
            HttpStatus.CONFLICT,
            "Phần giảng viên không đủ để khấu trừ thuế"
        );

        CourseOrder order = new CourseOrder();
        order.setBuyer(buyer);
        order.setStudent(student);
        order.setCourse(course);
        order.setOrderType(ORDER_TYPE);
        order.setStatus(OrderStatus.PENDING);
        order.setIdempotencyKey(key);
        order.setOriginalPrice(price);
        order.setDiscountAmount(BigDecimal.ZERO);
        order.setFinalPrice(checkout.getFinalPrice());
        order.setRevenueSplitRate(
            instructorPercent.stripTrailingZeros().toPlainString() + "/" + lumiPercent.stripTrailingZeros().toPlainString()
        );
        order.setInstructorSharePercent(instructorPercent);
        order.setInstructorAmount(instructorAmount);
        order.setPlatformAmount(platformAmount);
        order.setAccessDurationValue(checkout.getAccessDurationValue());
        order.setAccessDurationUnit(checkout.getAccessDurationUnit().name());
        order.setCreatedAt(now);
        order.setUpdatedAt(now);
        order.setExpiresAt(now.plus(15, ChronoUnit.MINUTES));
        order.setPricingSnapshot(
            objectMapper.writeValueAsString(
                Map.ofEntries(
                    Map.entry("schemaVersion", 3),
                    Map.entry("source", "LUMI_MARKETPLACE"),
                    Map.entry("instructorId", course.getAuthor().getId()),
                    Map.entry("originalPrice", price),
                    Map.entry("discountAmount", BigDecimal.ZERO),
                    Map.entry("courseSubtotal", price),
                    Map.entry("taxAmount", checkout.getTaxAmount()),
                    Map.entry("vatAmount", vatAmount),
                    Map.entry("pitAmount", pitAmount),
                    Map.entry("instructorVatRate", instructorVatRate),
                    Map.entry("instructorPitRate", instructorPitRate),
                    Map.entry("withheldTaxAmount", withheldTaxAmount),
                    Map.entry("instructorBeforeTaxAmount", instructorBeforeTaxAmount),
                    Map.entry("serviceFee", platformAmount),
                    Map.entry("serviceFeeIncludesVat", true),
                    Map.entry("serviceFeeVatRate", serviceFeeVatRate),
                    Map.entry("serviceFeeRevenue", platformRevenue),
                    Map.entry("serviceFeeVatAmount", platformVatAmount),
                    Map.entry("finalPrice", checkout.getFinalPrice()),
                    Map.entry("instructorSharePercent", instructorPercent),
                    Map.entry("platformSharePercent", lumiPercent),
                    Map.entry("instructorAmount", instructorAmount),
                    Map.entry("platformAmount", platformAmount)
                )
            )
        );
        return order;
    }

    private CreateCourseOrderResponseDTO toResponse(CourseOrder order, Instant now) {
        BigDecimal taxAmount = OrderPricingSnapshots.taxAmount(objectMapper, order);
        return CreateCourseOrderResponseDTO.builder()
            .orderId(order.getId())
            .courseId(order.getCourse().getId())
            .buyerId(order.getBuyer().getId())
            .studentId(order.getStudent().getId())
            .status(order.getStatus())
            .originalPrice(order.getOriginalPrice())
            .taxAmount(taxAmount)
            .finalPrice(order.getFinalPrice())
            .accessDurationValue(order.getAccessDurationValue())
            .accessDurationUnit(AccessDurationUnit.valueOf(order.getAccessDurationUnit()))
            .paymentRequired(isPaymentRequired(order, now))
            .createdAt(order.getCreatedAt())
            .expiresAt(order.getExpiresAt())
            .serverTime(now)
            .build();
    }
}
