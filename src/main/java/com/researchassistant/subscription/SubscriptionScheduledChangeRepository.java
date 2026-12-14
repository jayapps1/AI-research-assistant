package com.researchassistant.subscription;

import java.util.*;
import org.springframework.data.jpa.repository.*;

public interface SubscriptionScheduledChangeRepository extends JpaRepository<SubscriptionScheduledChange, UUID> {
    @Query("select c from SubscriptionScheduledChange c join fetch c.targetPlan where c.workspace.id=:workspaceId and c.status in ('SCHEDULED','PAYMENT_REQUIRED')")
    Optional<SubscriptionScheduledChange> findPending(UUID workspaceId);
}
