package com.researchassistant.billing.promotion;
import org.springframework.data.jpa.repository.*;
import jakarta.persistence.LockModeType;
import java.util.*;
public interface PromotionCampaignRepository extends JpaRepository<PromotionCampaign,UUID> {
 Optional<PromotionCampaign> findByCode(String code);
 @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select p from PromotionCampaign p where p.id=:id") Optional<PromotionCampaign> lock(UUID id);
}
