package com.jobexecutor.api.service;

import com.jobexecutor.api.repository.TenantRepository;
import com.jobexecutor.common.exception.JobNotFoundException;
import com.jobexecutor.common.model.Tenant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class TenantService {

    private final TenantRepository tenantRepository;

    public TenantService(TenantRepository tenantRepository) {
        this.tenantRepository = tenantRepository;
    }

    @Transactional(readOnly = true)
    public Tenant loadTenantWithConfig(UUID tenantId) {
        return tenantRepository.findActiveWithConfig(tenantId)
                .orElseThrow(() -> new JobNotFoundException(tenantId));
    }
}
