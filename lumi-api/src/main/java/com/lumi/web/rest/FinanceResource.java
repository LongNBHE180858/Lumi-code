package com.lumi.web.rest;

import com.lumi.service.finance.FinanceDTOs.*;
import com.lumi.service.finance.FinanceService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/finance")
@RequiredArgsConstructor
public class FinanceResource {

    private final FinanceService service;

    @GetMapping("/wallet")
    @PreAuthorize("hasRole('INSTRUCTOR')")
    public ResponseEntity<WalletView> wallet() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.wallet());
    }

    @GetMapping("/wallet/transactions")
    @PreAuthorize("hasRole('INSTRUCTOR')")
    public ResponseEntity<CursorPage<TransactionView>> transactions(
        @RequestParam(required = false) String cursor,
        @RequestParam(required = false) String type,
        @RequestParam(required = false) String bucket,
        @RequestParam(required = false) String search
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(service.transactionPage(cursor, type, bucket, search));
    }

    @GetMapping("/wallet/taxes")
    @PreAuthorize("hasRole('INSTRUCTOR')")
    public ResponseEntity<CursorPage<TaxRecordView>> taxes(
        @RequestParam(required = false) String cursor,
        @RequestParam(required = false) String search
    ) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.taxRecordPage(cursor, search));
    }

    @GetMapping("/admin/taxes")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<TaxRecordView>> adminTaxes(
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "10") int size
    ) {
        if (page < 0 || size < 1 || size > 100) return ResponseEntity.badRequest().build();
        Page<TaxRecordView> result = service.allTaxRecords(page, size);
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .header("X-Total-Count", String.valueOf(result.getTotalElements()))
            .body(result.getContent());
    }

    @PostMapping("/admin/taxes/{orderId}/remittance")
    @PreAuthorize("hasRole('ADMIN')")
    public TaxRecordView recordTaxRemittance(@PathVariable Long orderId, @Valid @RequestBody TaxRemittanceCreate request) {
        return service.recordTaxRemittance(orderId, request);
    }

    @GetMapping("/payouts/my")
    @PreAuthorize("hasRole('INSTRUCTOR')")
    public ResponseEntity<CursorPage<PayoutView>> myPayouts(
        @RequestParam(required = false) String cursor,
        @RequestParam(required = false) String status
    ) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.payoutPage(cursor, status));
    }

    @PostMapping("/payouts")
    @PreAuthorize("hasRole('INSTRUCTOR')")
    public PayoutView requestPayout(@Valid @RequestBody PayoutCreate request) {
        return service.requestPayout(request);
    }

    @GetMapping("/refunds/my")
    @PreAuthorize("hasRole('PARENT')")
    public ResponseEntity<List<RefundView>> myRefunds() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.myRefunds());
    }

    @GetMapping("/refunds/eligible-orders")
    @PreAuthorize("hasRole('PARENT')")
    public ResponseEntity<List<RefundEligibleOrderView>> eligibleRefundOrders() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.eligibleRefundOrders());
    }

    @PostMapping("/refunds")
    @PreAuthorize("hasRole('PARENT')")
    public RefundView requestRefund(@Valid @RequestBody RefundCreate request) {
        return service.requestRefund(request);
    }

    @GetMapping("/admin/payouts")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<PayoutView>> payouts(
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "10") int size
    ) {
        if (page < 0 || size < 1 || size > 100) return ResponseEntity.badRequest().build();
        Page<PayoutView> result = service.allPayouts(page, size);
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .header("X-Total-Count", String.valueOf(result.getTotalElements()))
            .body(result.getContent());
    }

    @PostMapping("/admin/payouts/{id}/decision")
    @PreAuthorize("hasRole('ADMIN')")
    public PayoutView decidePayout(@PathVariable Long id, @Valid @RequestBody Decision request) {
        return service.decidePayout(id, request);
    }

    @PostMapping("/admin/payouts/{id}/complete")
    @PreAuthorize("hasRole('ADMIN')")
    public PayoutView completePayout(@PathVariable Long id, @Valid @RequestBody Transfer request) {
        return service.completePayout(id, request);
    }

    @GetMapping("/admin/refunds")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<RefundView>> refunds(
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "10") int size
    ) {
        if (page < 0 || size < 1 || size > 100) return ResponseEntity.badRequest().build();
        Page<RefundView> result = service.allRefunds(page, size);
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .header("X-Total-Count", String.valueOf(result.getTotalElements()))
            .body(result.getContent());
    }

    @PostMapping("/admin/refunds/{id}/decision")
    @PreAuthorize("hasRole('ADMIN')")
    public RefundView decideRefund(@PathVariable Long id, @Valid @RequestBody Decision request) {
        return service.decideRefund(id, request);
    }

    @PostMapping("/admin/refunds/{id}/complete")
    @PreAuthorize("hasRole('ADMIN')")
    public RefundView completeRefund(@PathVariable Long id, @Valid @RequestBody Transfer request) {
        return service.completeRefund(id, request);
    }
}
