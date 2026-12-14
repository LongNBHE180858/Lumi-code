package com.lumi.web.rest;

import com.lumi.service.CourseCommissionService;
import com.lumi.service.CourseCommissionService.TaxRates;
import java.math.BigDecimal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/settings/course-commission")
@RequiredArgsConstructor
public class CourseCommissionResource {

    private final CourseCommissionService service;

    public record CommissionResponse(BigDecimal lumiPercent, BigDecimal instructorPercent, BigDecimal maxLumiPercent, TaxRates taxRates) {}

    public record UpdateCommissionRequest(BigDecimal lumiPercent) {}

    private CommissionResponse response(BigDecimal lumiPercent) {
        TaxRates taxRates = service.getTaxRates();
        return new CommissionResponse(lumiPercent, service.getInstructorPercent(lumiPercent), taxRates.maxLumiPercent(), taxRates);
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<CommissionResponse> getCommission() {
        BigDecimal lumiPercent = service.getLumiPercent();
        return ResponseEntity.ok(response(lumiPercent));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<CommissionResponse> updateCommission(@RequestBody UpdateCommissionRequest request) {
        BigDecimal lumiPercent = service.updateLumiPercent(request == null ? null : request.lumiPercent());
        return ResponseEntity.ok(response(lumiPercent));
    }

    @PutMapping("/tax-rates")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<CommissionResponse> updateTaxRates(@RequestBody TaxRates rates) {
        service.updateTaxRates(rates);
        return ResponseEntity.ok(response(service.getLumiPercent()));
    }
}
