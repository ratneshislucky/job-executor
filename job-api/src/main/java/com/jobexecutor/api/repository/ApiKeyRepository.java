package com.jobexecutor.api.repository;

import com.jobexecutor.common.model.ApiKey;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ApiKeyRepository extends JpaRepository<ApiKey, UUID> {

    Optional<ApiKey> findByKeyPrefixAndIsActiveTrue(String keyPrefix);

    List<ApiKey> findByTenantIdAndIsActiveTrue(UUID tenantId);
}
