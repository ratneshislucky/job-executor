package com.jobexecutor.api.repository;

import com.jobexecutor.common.model.Tenant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TenantRepository extends JpaRepository<Tenant, UUID> {

    Optional<Tenant> findBySlug(String slug);

    @Query("""
            SELECT t FROM Tenant t
            LEFT JOIN FETCH t.quotaConfig
            LEFT JOIN FETCH t.retryConfig
            WHERE t.id = :id AND t.isActive = true
            """)
    Optional<Tenant> findActiveWithConfig(@Param("id") UUID id);

    @Query("""
            SELECT t FROM Tenant t
            LEFT JOIN FETCH t.quotaConfig
            LEFT JOIN FETCH t.retryConfig
            ORDER BY t.createdAt DESC
            """)
    List<Tenant> findAllWithConfig();
}
