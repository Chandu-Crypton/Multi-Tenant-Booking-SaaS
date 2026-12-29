package com.booking.controller;

import com.booking.domain.entity.Tenant;
import com.booking.dto.AuthDtos.TenantSummary;
import com.booking.dto.BookingDtos.UpdateTenantStatusRequest;
import com.booking.exception.ApiException;
import com.booking.repository.TenantRepository;
import com.booking.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/tenants")
@PreAuthorize("hasRole('PLATFORM_ADMIN')")
public class AdminTenantController {

    private final TenantRepository tenantRepository;

    public AdminTenantController(TenantRepository tenantRepository) {
        this.tenantRepository = tenantRepository;
    }

    @GetMapping
    public ResponseEntity<List<TenantSummary>> listTenants() {
        List<TenantSummary> tenants = tenantRepository.findAll().stream()
                .map(AuthService::toTenantSummary)
                .toList();
        return ResponseEntity.ok(tenants);
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<TenantSummary> updateStatus(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateTenantStatusRequest request
    ) {
        Tenant tenant = tenantRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "TENANT_NOT_FOUND", "Tenant not found."));
        tenant.setStatus(request.status());
        return ResponseEntity.ok(AuthService.toTenantSummary(tenantRepository.saveAndFlush(tenant)));
    }
}
