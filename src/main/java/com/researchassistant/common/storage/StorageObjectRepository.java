package com.researchassistant.common.storage;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface StorageObjectRepository extends JpaRepository<StorageObjectEntity, UUID> {

    Optional<StorageObjectEntity> findByProviderAndStorageKey(StorageProvider provider, String storageKey);

    @org.springframework.data.jpa.repository.Query("""
            select coalesce(sum(s.sizeBytes), 0) from StorageObjectEntity s
            where s.workspaceId = :workspaceId and s.status in (
                com.researchassistant.common.storage.StorageObjectStatus.PENDING,
                com.researchassistant.common.storage.StorageObjectStatus.AVAILABLE,
                com.researchassistant.common.storage.StorageObjectStatus.TRASHED)
              and s.storageKey not like '%/temporary-visuals/%'
            """)
    long sumCapacityBytes(@org.springframework.data.repository.query.Param("workspaceId") UUID workspaceId);

    long countByStatus(StorageObjectStatus status);
}
