package com.lumi.web.rest;

import com.lumi.security.AuthoritiesConstants;
import com.lumi.service.TeacherTaxVerificationService;
import com.lumi.service.dto.TeacherTaxVerificationDTOs.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import tech.jhipster.web.util.PaginationUtil;

@RestController
@RequestMapping("/api/admin/teacher-tax-verifications")
@PreAuthorize("hasAuthority('" + AuthoritiesConstants.ADMIN + "')")
@RequiredArgsConstructor
public class AdminTeacherTaxVerificationResource {

    private final TeacherTaxVerificationService service;

    @GetMapping
    public ResponseEntity<List<AdminTaxVerificationView>> list(
        @RequestParam(defaultValue = "PENDING") String status,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "10") int size
    ) {
        if (page < 0 || size < 1 || size > 100) {
            return ResponseEntity.badRequest().build();
        }
        Page<AdminTaxVerificationView> result = service.listForAdmin(status, PageRequest.of(page, size));
        HttpHeaders headers = PaginationUtil.generatePaginationHttpHeaders(ServletUriComponentsBuilder.fromCurrentRequest(), result);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).headers(headers).body(result.getContent());
    }

    @GetMapping("/{id}")
    public ResponseEntity<AdminTaxVerificationView> get(@PathVariable Long id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.getForAdmin(id));
    }

    @PostMapping("/{id}/reveal")
    public ResponseEntity<RevealedTaxVerificationView> reveal(@PathVariable Long id, HttpServletRequest httpRequest) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(service.revealForAdmin(id, extractClientIp(httpRequest), httpRequest.getHeader("User-Agent")));
    }

    @PostMapping("/{id}/approve")
    public ResponseEntity<AdminTaxVerificationView> approve(@PathVariable Long id, HttpServletRequest httpRequest) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(service.approveForAdmin(id, extractClientIp(httpRequest), httpRequest.getHeader("User-Agent")));
    }

    @PostMapping("/{id}/reject")
    public ResponseEntity<AdminTaxVerificationView> reject(
        @PathVariable Long id,
        @Valid @RequestBody RejectTaxVerificationRequest request,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(service.rejectForAdmin(id, request.reason(), extractClientIp(httpRequest), httpRequest.getHeader("User-Agent")));
    }

    private static String extractClientIp(HttpServletRequest request) {
        if (request == null) return null;
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
