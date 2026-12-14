package com.researchassistant.common.storage;

import com.researchassistant.usage.*;
import com.researchassistant.subscription.PlanFeature;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class StorageQuotaEnforcementTest {
    @Test void persistentUploadsCheckCapacityBeforeCreatingMetadata(){
        var quotas=mock(QuotaService.class);var repository=mock(StorageObjectRepository.class);var storage=mock(ObjectStorageService.class);var ws=UUID.randomUUID();
        doThrow(new IllegalStateException("Capacity exceeded")).when(quotas).requireWithinQuota(ws,PlanFeature.STORAGE,UsageMetricType.STORAGE_BYTES,100L);
        var metadata=new StorageObjectMetadataService(repository,storage,quotas);
        assertThatThrownBy(()->metadata.createPending(UUID.randomUUID(),ws,UUID.randomUUID(),StorageObjectCategory.IMAGE,"projects/figure.png","figure.png","figure.png","image/png",100,null)).hasMessage("Capacity exceeded");
        verifyNoInteractions(repository);
    }
    @Test void largerProviderObjectCannotBypassReservedByteCapacity(){
        var quotas=mock(QuotaService.class);var repository=mock(StorageObjectRepository.class);var metadata=new StorageObjectMetadataService(repository,mock(ObjectStorageService.class),quotas);var id=UUID.randomUUID();var ws=UUID.randomUUID();
        var object=new StorageObjectEntity();object.setId(id);object.setWorkspaceId(ws);object.setStorageKey("projects/figure.png");object.setSizeBytes(100);object.setStatus(StorageObjectStatus.PENDING);when(repository.findById(id)).thenReturn(Optional.of(object));
        var stored=mock(StoredObject.class);when(stored.sizeBytes()).thenReturn(150L);
        doThrow(new IllegalStateException("Capacity exceeded")).when(quotas).requireWithinQuota(ws,PlanFeature.STORAGE,UsageMetricType.STORAGE_BYTES,50L);
        assertThatThrownBy(()->metadata.markAvailable(id,stored)).hasMessage("Capacity exceeded");assertThat(object.getStatus()).isEqualTo(StorageObjectStatus.PENDING);assertThat(object.getSizeBytes()).isEqualTo(100);
    }
}
