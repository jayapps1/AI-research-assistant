package com.researchassistant.billing.promotion;
import com.researchassistant.billing.aicredit.service.AiCreditService;
import com.researchassistant.subscription.ComplimentaryAccessService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.jdbc.core.JdbcTemplate;
import java.time.*;
import java.util.*;
@Component
public class PromotionCreditMaintenance {
 private final PromotionService promotions;private final ComplimentaryAccessService grants;private final AiCreditService credits;private final JdbcTemplate jdbc;private final Clock clock;
 private static final org.slf4j.Logger log=org.slf4j.LoggerFactory.getLogger(PromotionCreditMaintenance.class);
 public PromotionCreditMaintenance(PromotionService promotions,ComplimentaryAccessService grants,AiCreditService credits,JdbcTemplate jdbc,@org.springframework.beans.factory.annotation.Qualifier("systemClock") Clock clock){this.promotions=promotions;this.grants=grants;this.credits=credits;this.jdbc=jdbc;this.clock=clock;}
 @Scheduled(initialDelayString="${app.billing.promotion-credit-maintenance-ms:60000}",fixedDelayString="${app.billing.promotion-credit-maintenance-ms:60000}") public void run(){promotions.maintain();grants.reconcileValidity();for(UUID ws:jdbc.queryForList("select distinct workspace_id from ai_credit_lots where status='ACTIVE' and expires_at<=? and remaining_amount>0 limit 200",UUID.class,OffsetDateTime.now(clock))){try{credits.expireWorkspace(ws);}catch(RuntimeException e){log.error("Credit expiration failed for workspace {} ({})",ws,e.getClass().getSimpleName());}}}
}
