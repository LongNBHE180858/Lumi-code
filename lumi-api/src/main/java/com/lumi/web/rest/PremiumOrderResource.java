package com.lumi.web.rest;

import com.lumi.service.dto.PremiumPurchaseDTOs.AdminOrderView;
import com.lumi.service.dto.PremiumPurchaseDTOs.CreateOrderRequest;
import com.lumi.service.dto.PremiumPurchaseDTOs.OrderView;
import com.lumi.service.dto.PremiumPurchaseDTOs.PaymentView;
import com.lumi.service.dto.PremiumPurchaseDTOs.PlanView;
import com.lumi.service.payment.PremiumOrderService;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class PremiumOrderResource {

    private final PremiumOrderService service;

    public PremiumOrderResource(PremiumOrderService service) {
        this.service = service;
    }

    @GetMapping("/premium-packages")
    public ResponseEntity<List<PlanView>> availablePlans() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.availablePlans());
    }

    @PostMapping("/premium-orders")
    @PreAuthorize("hasAnyRole('PARENT', 'INSTRUCTOR')")
    public ResponseEntity<OrderView> create(@RequestBody CreateOrderRequest request, @RequestHeader("Idempotency-Key") UUID key) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(service.create(request == null ? null : request.planId(), key));
    }

    @GetMapping("/premium-orders/my")
    @PreAuthorize("hasAnyRole('PARENT', 'INSTRUCTOR')")
    public ResponseEntity<List<OrderView>> mine() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.mine());
    }

    @GetMapping("/premium-orders/{orderId}")
    @PreAuthorize("hasAnyRole('PARENT', 'INSTRUCTOR')")
    public ResponseEntity<OrderView> get(@PathVariable Long orderId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.get(orderId));
    }

    @GetMapping("/premium-orders/{orderId}/payment-info")
    @PreAuthorize("hasAnyRole('PARENT', 'INSTRUCTOR')")
    public ResponseEntity<PaymentView> paymentInfo(@PathVariable Long orderId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.paymentInfo(orderId));
    }

    @GetMapping("/admin/premium-orders")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Page<AdminOrderView>> adminOrders(
        @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.adminOrders(pageable));
    }
}
