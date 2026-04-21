package com.jobexecutor.api.controller;

import com.jobexecutor.api.dto.response.ApiResponse;
import com.jobexecutor.api.dto.response.TenantResponse;
import com.jobexecutor.api.security.TenantPrincipal;
import com.jobexecutor.api.service.TenantService;
import com.jobexecutor.common.model.Tenant;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/tenant")
public class TenantController {

    private final TenantService tenantService;

    public TenantController(TenantService tenantService) {
        this.tenantService = tenantService;
    }

    @GetMapping
    public ApiResponse<TenantResponse> getTenant(@AuthenticationPrincipal TenantPrincipal principal) {
        Tenant tenant = tenantService.loadTenantWithConfig(principal.tenantId());
        return ApiResponse.ok(TenantResponse.from(tenant));
    }
}
