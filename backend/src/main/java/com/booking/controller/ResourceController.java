package com.booking.controller;

import com.booking.dto.ResourceDtos.AvailabilityRuleResponse;
import com.booking.dto.ResourceDtos.CreateAvailabilityRuleRequest;
import com.booking.dto.ResourceDtos.CreateResourceRequest;
import com.booking.dto.ResourceDtos.ResourceResponse;
import com.booking.dto.ResourceDtos.UpdateResourceRequest;
import com.booking.service.ResourceService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/resources")
public class ResourceController {

    private final ResourceService resourceService;

    public ResourceController(ResourceService resourceService) {
        this.resourceService = resourceService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('OWNER','MANAGER','STAFF','CLIENT')")
    public ResponseEntity<List<ResourceResponse>> listResources() {
        return ResponseEntity.ok(resourceService.listResources(false));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public ResponseEntity<ResourceResponse> createResource(@Valid @RequestBody CreateResourceRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(resourceService.createResource(request));
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public ResponseEntity<ResourceResponse> updateResource(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateResourceRequest request
    ) {
        return ResponseEntity.ok(resourceService.updateResource(id, request));
    }

    @GetMapping("/{id}/availability-rules")
    @PreAuthorize("hasAnyRole('OWNER','MANAGER','STAFF','CLIENT')")
    public ResponseEntity<List<AvailabilityRuleResponse>> listAvailabilityRules(@PathVariable UUID id) {
        return ResponseEntity.ok(resourceService.listAvailabilityRules(id));
    }

    @PostMapping("/{id}/availability-rules")
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public ResponseEntity<AvailabilityRuleResponse> createAvailabilityRule(
            @PathVariable UUID id,
            @Valid @RequestBody CreateAvailabilityRuleRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(resourceService.createAvailabilityRule(id, request));
    }
}
