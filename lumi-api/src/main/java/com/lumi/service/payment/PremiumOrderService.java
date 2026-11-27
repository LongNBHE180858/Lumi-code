package com.lumi.service.payment;

import com.lumi.config.SePayProperties;
import com.lumi.domain.CourseOrder;
import com.lumi.domain.SystemPlan;
import com.lumi.domain.User;
import com.lumi.domain.enumeration.OrderStatus;
import com.lumi.domain.enumeration.PremiumPackageStatus;
import com.lumi.domain.enumeration.PremiumPackageType;
import com.lumi.domain.enumeration.SePayWebhookStatus;
import com.lumi.repository.PaymentRepository;
import com.lumi.repository.PremiumOrderRepository;
import com.lumi.repository.PremiumPlanRepository;
import com.lumi.repository.PremiumWebhookEventRepository;
import com.lumi.repository.UserRepository;
import com.lumi.security.AuthoritiesConstants;
import com.lumi.security.SecurityUtils;
import com.lumi.service.dto.PremiumPurchaseDTOs.AdminOrderView;
import com.lumi.service.dto.PremiumPurchaseDTOs.OrderView;
import com.lumi.service.dto.PremiumPurchaseDTOs.PaymentView;
import com.lumi.service.dto.PremiumPurchaseDTOs.PlanView;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class PremiumOrderService {

    private static final String ORDER_TYPE = "PREMIUM";

    private final PremiumPlanRepository plans;
    private final PremiumOrderRepository orders;
    private final UserRepository users;
    private final SePayQrService qrService;
    private final ObjectMapper objectMapper;
    private final SePayProperties sePayProperties;
    private final PaymentRepository payments;
    private final PremiumWebhookEventRepository webhookEvents;

    public PremiumOrderService(
        PremiumPlanRepository plans,
        PremiumOrderRepository orders,
        UserRepository users,
        SePayQrService qrService,
        ObjectMapper objectMapper,
        SePayProperties sePayProperties,
        PaymentRepository payments,
        PremiumWebhookEventRepository webhookEvents
    ) {
        this.plans = plans;
        this.orders = orders;
        this.users = users;
        this.qrService = qrService;
        this.objectMapper = objectMapper;
        this.sePayProperties = sePayProperties;
        this.payments = payments;
        this.webhookEvents = webhookEvents;
    }

    @Transactional(readOnly = true)
    public List<PlanView> availablePlans() {
        return plans
            .findByStatusOrderByPriceAscIdAsc(PremiumPackageStatus.AVAILABLE.name())
            .stream()
            .filter(plan -> {
                PremiumPackageType type = packageType(plan);
                return type != null && !type.isDiscontinued() && validPaidPrice(plan.getPrice());
            })
            .map(this::toPlanView)
            .toList();
    }

    @Transactional
    @PreAuthorize("hasAnyRole('PARENT', 'INSTRUCTOR')")
    public OrderView create(Long planId, UUID idempotencyKey) {
        if (planId == null || planId <= 0 || idempotencyKey == null) throw badRequest("Thông tin mua gói không hợp lệ.");
        if (!paymentReady()) throw new ResponseStatusException(
            HttpStatus.SERVICE_UNAVAILABLE,
            "Thanh toán Premium chưa được cấu hình đầy đủ."
        );

        User buyer = currentBuyer();
        users.findForPurchaseAccess(buyer.getId()).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        String key =
            (hasRole(buyer, "PARENT") ? "parent-premium-order:" : "instructor-premium-order:") + buyer.getId() + ":" + idempotencyKey;
        Instant now = Instant.now();
        CourseOrder existing = orders.findByIdempotencyKey(key).orElse(null);
        if (existing != null) {
            if (
                existing.getBuyer() == null ||
                !buyer.getId().equals(existing.getBuyer().getId()) ||
                existing.getPlan() == null ||
                !planId.equals(existing.getPlan().getId()) ||
                !ORDER_TYPE.equals(existing.getOrderType())
            ) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Mã chống trùng không phù hợp với yêu cầu này.");
            }
            PremiumPackageType existingType = packageType(existing.getPlan());
            if (existingType != null && existingType.isDiscontinued() && existing.getStatus() == OrderStatus.PENDING) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Gói này đã ngừng bán.");
            }
            return toOrderView(existing, now);
        }

        SystemPlan plan = plans
            .findByIdForUpdate(planId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy gói."));
        PremiumPackageType type = packageType(plan);
        if (
            type == null ||
            type.isDiscontinued() ||
            !hasRole(buyer, type.getTargetRole()) ||
            !PremiumPackageStatus.AVAILABLE.name().equals(plan.getStatus()) ||
            !validPaidPrice(plan.getPrice())
        ) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Gói này hiện không thể mua.");
        }
        for (CourseOrder paid : orders.findByBuyerIdAndOrderTypeAndStatus(buyer.getId(), ORDER_TYPE, OrderStatus.PAID)) {
            if (paid.getEntitlementExpiresAt() == null || paid.getEntitlementExpiresAt().isAfter(now)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Bạn đã có gói Premium còn hạn.");
            }
        }
        for (CourseOrder pending : orders.findByBuyerIdAndOrderTypeAndStatus(buyer.getId(), ORDER_TYPE, OrderStatus.PENDING)) {
            if (pending.getExpiresAt() != null && pending.getExpiresAt().isAfter(now)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Bạn đã có đơn Premium đang chờ thanh toán.");
            }
            pending.setStatus(OrderStatus.EXPIRED);
            pending.setUpdatedAt(now);
        }

        CourseOrder order = new CourseOrder();
        order.setBuyer(buyer);
        order.setPlan(plan);
        order.setOrderType(ORDER_TYPE);
        order.setStatus(OrderStatus.PENDING);
        order.setIdempotencyKey(key);
        order.setOriginalPrice(plan.getPrice());
        order.setDiscountAmount(BigDecimal.ZERO);
        order.setFinalPrice(plan.getPrice());
        order.setInstructorSharePercent(BigDecimal.ZERO);
        order.setInstructorAmount(BigDecimal.ZERO);
        order.setPlatformAmount(plan.getPrice());
        order.setAccessDurationValue(plan.getDurationDays());
        order.setAccessDurationUnit("DAY");
        order.setCreatedAt(now);
        order.setUpdatedAt(now);
        order.setExpiresAt(now.plus(15, ChronoUnit.MINUTES));

        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("schemaVersion", 1);
        snapshot.put("planId", plan.getId());
        snapshot.put("packageKey", plan.getPackageKey());
        snapshot.put("name", plan.getName());
        snapshot.put("packageType", type.name());
        snapshot.put("price", plan.getPrice());
        snapshot.put("durationDays", plan.getDurationDays());
        snapshot.put("storageQuotaMb", plan.getStorageQuotaMb());
        snapshot.put("aiGenerationLimit", plan.getAiGenerationLimit());
        snapshot.put("aiLimitPeriod", plan.getAiLimitPeriod());
        snapshot.put("features", plan.getFeatures());
        snapshot.put("coveredPeople", coveredPeople(type));
        order.setPlanSnapshot(objectMapper.writeValueAsString(snapshot));
        order.setPricingSnapshot(
            objectMapper.writeValueAsString(
                Map.of("schemaVersion", 1, "currency", "VND", "finalPrice", plan.getPrice(), "refundable", false)
            )
        );
        return toOrderView(orders.saveAndFlush(order), Instant.now());
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyRole('PARENT', 'INSTRUCTOR')")
    public List<OrderView> mine() {
        User buyer = currentBuyer();
        Instant now = Instant.now();
        return orders
            .findByBuyerIdAndOrderTypeOrderByCreatedAtDescIdDesc(buyer.getId(), ORDER_TYPE)
            .stream()
            .map(order -> toOrderView(order, now))
            .toList();
    }

    @Transactional
    @PreAuthorize("hasAnyRole('PARENT', 'INSTRUCTOR')")
    public OrderView get(Long orderId) {
        User buyer = currentBuyer();
        CourseOrder order = ownedOrder(orderId, buyer.getId());
        Instant now = Instant.now();
        if (order.getStatus() == OrderStatus.PENDING && order.getExpiresAt() != null && !order.getExpiresAt().isAfter(now)) {
            orders.expirePendingPremiumOrder(orderId, buyer.getId(), now);
            order = ownedOrder(orderId, buyer.getId());
        }
        return toOrderView(order, now);
    }

    @Transactional
    @PreAuthorize("hasAnyRole('PARENT', 'INSTRUCTOR')")
    public PaymentView paymentInfo(Long orderId) {
        OrderView view = get(orderId);
        if (("INSTRUCTOR_CLASS".equals(view.packageType()) || "PARENT_PERSONAL".equals(view.packageType())) && view.paymentRequired()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Gói này đã ngừng bán.");
        }
        return new PaymentView(
            view.orderId(),
            view.status(),
            view.paymentRequired(),
            view.expiresAt(),
            view.serverTime(),
            view.paymentRequired() ? qrService.buildPaymentInfo(orderId, view.amount()) : null
        );
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('ADMIN')")
    public Page<AdminOrderView> adminOrders(Pageable pageable) {
        Instant now = Instant.now();
        return orders.findByOrderTypeOrderByCreatedAtDescIdDesc(ORDER_TYPE, pageable).map(order -> {
            var payment = payments.findFirstByOrderIdAndStatusOrderByPaidAtDesc(order.getId(), "SUCCESS").orElse(null);
            var review = webhookEvents
                .findFirstByOrderIdAndProcessingStatusOrderByReceivedAtDesc(order.getId(), SePayWebhookStatus.REVIEW_REQUIRED)
                .orElse(null);
            return new AdminOrderView(
                toOrderView(order, now),
                order.getBuyer().getLogin(),
                payment == null ? null : payment.getPaymentReference(),
                payment == null ? null : payment.getStatus(),
                review == null ? null : review.getProcessingReason()
            );
        });
    }

    private CourseOrder ownedOrder(Long orderId, Long buyerId) {
        if (orderId == null || orderId <= 0) throw badRequest("Mã đơn hàng không hợp lệ.");
        return orders
            .findByIdAndBuyerIdAndOrderType(orderId, buyerId, ORDER_TYPE)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn Premium."));
    }

    private PremiumPackageType packageType(SystemPlan plan) {
        return PremiumPackageType.from(plan.getPlanType(), plan.getTargetRole());
    }

    private User currentBuyer() {
        String login = SecurityUtils.getCurrentUserLogin().orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        User buyer = users
            .findOneByLogin(login)
            .filter(User::isActivated)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (!hasRole(buyer, "PARENT") && !hasRole(buyer, "INSTRUCTOR")) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return buyer;
    }

    private boolean hasRole(User user, String role) {
        String authority = "PARENT".equals(role) ? AuthoritiesConstants.PARENT : AuthoritiesConstants.INSTRUCTOR;
        return user
            .getAuthorities()
            .stream()
            .anyMatch(item -> authority.equals(item.getName()));
    }

    private Integer coveredPeople(PremiumPackageType type) {
        if (type == PremiumPackageType.PARENT_FAMILY) return 4;
        if (type == PremiumPackageType.INSTRUCTOR_CLASS) return null;
        return 1;
    }

    private JsonNode snapshot(CourseOrder order) {
        if (order.getPlanSnapshot() == null) return objectMapper.createObjectNode();
        return objectMapper.readTree(order.getPlanSnapshot());
    }

    private boolean validPaidPrice(BigDecimal price) {
        return price != null && price.signum() > 0 && price.stripTrailingZeros().scale() <= 0;
    }

    private PlanView toPlanView(SystemPlan plan) {
        PremiumPackageType type = packageType(plan);
        return new PlanView(
            plan.getId(),
            plan.getName(),
            type.name(),
            plan.getPrice(),
            plan.getDurationDays(),
            coveredPeople(type),
            paymentReady()
        );
    }

    private boolean paymentReady() {
        return (
            sePayProperties.isEnabled() &&
            sePayProperties.isWebhookEnabled() &&
            StringUtils.hasText(sePayProperties.getBankCode()) &&
            StringUtils.hasText(sePayProperties.getBankName()) &&
            StringUtils.hasText(sePayProperties.getAccountNumber()) &&
            StringUtils.hasText(sePayProperties.getAccountName()) &&
            StringUtils.hasText(sePayProperties.getWebhookSecret())
        );
    }

    private OrderView toOrderView(CourseOrder order, Instant now) {
        SystemPlan plan = order.getPlan();
        JsonNode snapshot = snapshot(order);
        OrderStatus status = order.getStatus();
        if (status == OrderStatus.PENDING && order.getExpiresAt() != null && !order.getExpiresAt().isAfter(now)) status =
            OrderStatus.EXPIRED;
        return new OrderView(
            order.getId(),
            order.getBuyer().getId(),
            plan.getId(),
            snapshot.path("packageKey").asText(plan.getPackageKey()),
            snapshot.path("name").asText(plan.getName()),
            snapshot.path("packageType").asText(packageType(plan).name()),
            order.getFinalPrice(),
            status,
            order.getCreatedAt(),
            order.getExpiresAt(),
            order.getPaidAt(),
            order.getEntitlementStartsAt(),
            order.getEntitlementExpiresAt(),
            status == OrderStatus.PENDING,
            now
        );
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
