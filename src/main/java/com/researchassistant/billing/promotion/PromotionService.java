package com.researchassistant.billing.promotion;

import com.researchassistant.audit.*;
import com.researchassistant.billing.*;
import com.researchassistant.billing.aicredit.service.AiCreditService;
import com.researchassistant.common.exception.ResourceNotFoundException;
import com.researchassistant.identity.entity.User;
import com.researchassistant.subscription.*;
import com.researchassistant.workspace.entity.Workspace;
import jakarta.persistence.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.*;
import java.math.*;
import java.util.*;

@Service @Transactional
public class PromotionService {
 private final PromotionCampaignRepository campaigns;
 private final SubscriptionPlanRepository plans;
 private final SubscriptionPlanPriceRepository prices;
 private final com.researchassistant.billing.aicredit.repository.AiCreditPackRepository packs;
 private final AiCreditService credits;
 private final ComplimentaryAccessService complimentary;
 private final AuditEventService audit;
 private final JdbcTemplate jdbc;
 private final ObjectMapper json;
 private final Clock clock;
 @PersistenceContext private EntityManager em;
 public PromotionService(PromotionCampaignRepository campaigns,SubscriptionPlanRepository plans,SubscriptionPlanPriceRepository prices,
     com.researchassistant.billing.aicredit.repository.AiCreditPackRepository packs,AiCreditService credits,ComplimentaryAccessService complimentary,AuditEventService audit,JdbcTemplate jdbc,ObjectMapper json,@org.springframework.beans.factory.annotation.Qualifier("systemClock") Clock clock){
  this.campaigns=campaigns;this.plans=plans;this.prices=prices;this.packs=packs;this.credits=credits;this.complimentary=complimentary;this.audit=audit;this.jdbc=jdbc;this.json=json;this.clock=clock;
 }
 private OffsetDateTime now(){return OffsetDateTime.now(clock);}
 public static String normalize(String code){if(code==null||!code.trim().toUpperCase(Locale.ROOT).matches("[A-Z0-9][A-Z0-9_-]{1,59}"))throw new IllegalArgumentException("Promotion code must contain 2-60 letters, digits, underscores or hyphens.");return code.trim().toUpperCase(Locale.ROOT);}
 private void lockWorkspace(UUID id){if(em.find(Workspace.class,id,LockModeType.PESSIMISTIC_WRITE)==null)throw new ResourceNotFoundException("Workspace not found.");}
 private PromotionCampaign lock(UUID id){var c=campaigns.lock(id).orElseThrow(()->new ResourceNotFoundException("Promotion not found."));em.refresh(c);return c;}
 private String encode(Object value){try{return json.writeValueAsString(value);}catch(Exception e){throw new IllegalStateException("Cannot store promotion terms",e);}}
 public PromotionCampaign save(UUID id,PromotionCampaign input,User admin){
  var submitted=new PromotionCampaign();org.springframework.beans.BeanUtils.copyProperties(input,submitted);submitted.setApplicablePlanIds(input.getApplicablePlanIds()==null?new HashSet<>():new HashSet<>(input.getApplicablePlanIds()));submitted.setApplicableBillingIntervals(input.getApplicableBillingIntervals()==null?new HashSet<>():new HashSet<>(input.getApplicableBillingIntervals()));input=submitted;
  var c=id==null?new PromotionCampaign():lock(id);String code=normalize(input.getCode());
  // Campaign edits affect future eligibility only. Financial totals and redemption details
  // read immutable intent/redemption snapshots; never recalculate historical terms here.
  if(id!=null&&!c.getCode().equals(code)&&count("select count(*) from promotion_redemptions where promotion_id=?",id)>0)throw new IllegalArgumentException("A used campaign code is immutable.");
  if(input.getName()==null||input.getName().isBlank()||input.getName().length()>160)throw new IllegalArgumentException("A campaign name is required (maximum 160 characters).");
  if(input.getPromotionType()==null||input.getPurchaseType()==null||input.getStatus()==null||input.getStartsAt()==null||input.getEndsAt()==null||!input.getEndsAt().isAfter(input.getStartsAt()))throw new IllegalArgumentException("Campaign type, purchase type, status and a valid date range are required.");
  if(input.isStackable())throw new IllegalArgumentException("Promotion stacking is not supported.");
  if(input.getMaxRedemptions()!=null&&input.getMaxRedemptions()<=0||input.getMaxRedemptionsPerWorkspace()!=null&&input.getMaxRedemptionsPerWorkspace()<=0)throw new IllegalArgumentException("Redemption limits must be positive.");
  if(input.getPromotionType()==PromotionType.PERCENTAGE_DISCOUNT&&(input.getPercentageValue()==null||input.getPercentageValue().signum()<=0||input.getPercentageValue().compareTo(BigDecimal.valueOf(100))>0))throw new IllegalArgumentException("Percentage must be greater than 0 and at most 100.");
  if(input.getPromotionType()==PromotionType.FIXED_AMOUNT_DISCOUNT&&(input.getFixedAmount()==null||input.getFixedAmount().signum()<=0||input.getCurrency()==null))throw new IllegalArgumentException("A positive fixed discount and currency are required.");
  if(input.getPromotionType()==PromotionType.BONUS_AI_CREDITS&&(input.getBonusAiCredits()==null||input.getBonusAiCredits().signum()<=0))throw new IllegalArgumentException("Bonus credits must be positive.");
  if(input.getCurrency()!=null&&!input.getCurrency().toUpperCase(Locale.ROOT).matches("[A-Z]{3}"))throw new IllegalArgumentException("Use an ISO currency code.");
  if(input.getCreditValidityDays()!=null&&input.getCreditValidityDays()<=0)throw new IllegalArgumentException("Credit validity must be positive.");
  if(input.getCreditValidityDays()!=null&&input.getCreditExpiresAt()!=null)throw new IllegalArgumentException("Choose a fixed expiry or validity duration, not both.");
  if(input.isFirstPaidSubscriptionOnly()&&input.getPurchaseType()!=PromotionPurchaseType.SUBSCRIPTION)throw new IllegalArgumentException("First-subscription campaigns require a subscription purchase.");
  boolean access=input.getPromotionType()==PromotionType.PLAN_ACCESS||input.getPromotionType()==PromotionType.FREE_TRIAL;
  if(access){if(input.getPurchaseType()!=PromotionPurchaseType.DIRECT||input.getAccessPlanId()==null||input.getAccessDays()==null||input.getAccessDays()<=0||input.getAccessDays()>3650)throw new IllegalArgumentException("Access campaigns require a target plan and 1-3650 access days.");var target=plans.findById(input.getAccessPlanId()).orElseThrow();if(target.getStatus()!=SubscriptionPlanStatus.ACTIVE||target.getTierRank()==null||target.getTierRank()==0)throw new IllegalArgumentException("Select an active paid-tier access plan.");}
  if(input.getPurchaseType()==PromotionPurchaseType.DIRECT&&!access&&input.getPromotionType()!=PromotionType.BONUS_AI_CREDITS)throw new IllegalArgumentException("Discounts require a paid purchase.");
  if(input.getApplicablePlanIds()==null)input.setApplicablePlanIds(new HashSet<>());if(input.getApplicableBillingIntervals()==null)input.setApplicableBillingIntervals(new HashSet<>());
  for(UUID plan:input.getApplicablePlanIds())if(!plans.existsById(plan))throw new IllegalArgumentException("Unknown applicable plan.");
  if(id!=null&&input.getMaxRedemptions()!=null&&capacityUsed(c.getId(),null)>input.getMaxRedemptions())throw new IllegalArgumentException("Limit cannot be below existing redemptions and reservations.");
  var created=c.getCreatedAt();org.springframework.beans.BeanUtils.copyProperties(input,c,"id","createdBy","createdAt","updatedAt");c.setCode(code);c.setCreatedBy(id==null?admin.getId():c.getCreatedBy());c.setCreatedAt(created==null?now():created);c.setUpdatedAt(now());if(c.getCurrency()!=null)c.setCurrency(c.getCurrency().toUpperCase(Locale.ROOT));
  c=campaigns.saveAndFlush(c);audit.record(admin.getId(),"ADMIN",null,null,AuditEventType.PROMOTION_UPDATED,"PromotionCampaign",c.getId(),encode(Map.of("action",id==null?"CREATED":"UPDATED","code",code)));return c;
 }
 public Map<String,Object> response(PromotionCampaign c){
  Map<String,Object> out=json.convertValue(c,new com.fasterxml.jackson.core.type.TypeReference<LinkedHashMap<String,Object>>(){});out.put("redemptions",count("select count(*) from promotion_redemptions where promotion_id=? and status='REDEEMED'",c.getId()));return out;
 }
 public org.springframework.data.domain.Page<Map<String,Object>> list(org.springframework.data.domain.Pageable page){return campaigns.findAll(page).map(this::response);}
 public Map<String,Object> get(UUID id){return response(campaigns.findById(id).orElseThrow(()->new ResourceNotFoundException("Promotion not found.")));}
 public Map<String,Object> setStatus(UUID id,PromotionStatus status,User admin){var c=lock(id);if(status==null)throw new IllegalArgumentException("Status is required.");c.setStatus(status);c.setUpdatedAt(now());if(status==PromotionStatus.PAUSED)c.setPausedAt(now());audit.record(admin.getId(),"ADMIN",null,null,AuditEventType.PROMOTION_UPDATED,"PromotionCampaign",id,encode(Map.of("status",status)));return response(c);}
 private long count(String sql,Object...args){return jdbc.queryForObject(sql,Long.class,args);}
 private long capacityUsed(UUID promotion,UUID workspace){String sql="select count(*) from promotion_redemptions where promotion_id=? and (status='REDEEMED' or (status='RESERVED' and expires_at>?))";return workspace==null?count(sql,promotion,now()):count(sql+" and workspace_id=?",promotion,now(),workspace);}
 private void eligibility(PromotionCampaign c,UUID ws,PromotionPurchaseType purchase,UUID plan,BillingInterval interval,String currency,UUID ownIntent){
  boolean live=c.getStatus()==PromotionStatus.ACTIVE||c.getStatus()==PromotionStatus.SCHEDULED;
  if(!live||now().isBefore(c.getStartsAt())||!now().isBefore(c.getEndsAt()))throw new IllegalArgumentException("This promotion is not currently available.");
  if(c.getPurchaseType()!=purchase)throw new IllegalArgumentException("This promotion is not eligible for this purchase type.");
  if(!c.getApplicablePlanIds().isEmpty()&&(plan==null||!c.getApplicablePlanIds().contains(plan)))throw new IllegalArgumentException("This promotion does not apply to the selected plan.");
  if(!c.getApplicableBillingIntervals().isEmpty()&&(interval==null||!c.getApplicableBillingIntervals().contains(interval)))throw new IllegalArgumentException("This promotion does not apply to the billing interval.");
  if(c.getCurrency()!=null&&!c.getCurrency().equalsIgnoreCase(currency))throw new IllegalArgumentException("Promotion currency does not match this purchase.");
  firstCustomer(ws,c.isNewCustomersOnly(),c.isFirstPaidSubscriptionOnly(),ownIntent);
  if(c.getMaxRedemptions()!=null&&capacityUsed(c.getId(),null)>=c.getMaxRedemptions())throw new IllegalArgumentException("Promotion redemption limit reached.");
  if(c.getMaxRedemptionsPerWorkspace()!=null&&capacityUsed(c.getId(),ws)>=c.getMaxRedemptionsPerWorkspace())throw new IllegalArgumentException("This workspace has already used its promotion allowance.");
 }
 private void firstCustomer(UUID ws,boolean newOnly,boolean firstOnly,UUID own){
  if(!newOnly&&!firstOnly)return;
  long payments=count("select count(*) from billing_payment_intents where workspace_id=? and settled_at is not null and (?::uuid is null or id<>?::uuid)"+(firstOnly&&!newOnly?" and purchase_type='SUBSCRIPTION'":""),ws,own,own);
  long paidRows=count("select count(*) from workspace_subscriptions where workspace_id=? and access_source='PAID'",ws);
  if(payments>0||paidRows>0)throw new IllegalArgumentException("This promotion is limited to eligible first-time paying customers.");
 }
 private PromotionCampaign byCode(String code){return campaigns.findByCode(normalize(code)).orElseThrow(()->new IllegalArgumentException("Promotion code was not found."));}
 private BigDecimal discount(PromotionCampaign c,BigDecimal base){return switch(c.getPromotionType()){case PERCENTAGE_DISCOUNT->base.multiply(c.getPercentageValue()).divide(BigDecimal.valueOf(100),2,RoundingMode.HALF_UP).min(base);case FIXED_AMOUNT_DISCOUNT->c.getFixedAmount().setScale(2,RoundingMode.HALF_UP).min(base);default->BigDecimal.ZERO.setScale(2);};}
 public record PreviewRequest(String code,String planCode,BillingInterval billingInterval,PromotionPurchaseType purchaseType,String creditPackCode){}
 public Map<String,Object> preview(UUID ws,PreviewRequest request){
  lockWorkspace(ws);try{
   var c=lock(byCode(request.code()).getId());PromotionPurchaseType type=request.purchaseType()==null?PromotionPurchaseType.SUBSCRIPTION:request.purchaseType();
   UUID plan=null;BigDecimal base=BigDecimal.ZERO;String currency=c.getCurrency();BillingInterval interval=request.billingInterval();
   if(type==PromotionPurchaseType.SUBSCRIPTION){var p=plans.findByCodeIgnoreCase(request.planCode()).orElseThrow(()->new IllegalArgumentException("Select a plan."));plan=p.getId();if(!p.isPubliclyAvailable()||p.getStatus()!=SubscriptionPlanStatus.ACTIVE||p.getTierRank()==null||p.getTierRank()==0)throw new IllegalArgumentException("Select an available paid plan.");var price=prices.findByPlanCodeIgnoreCaseAndBillingIntervalAndActiveTrue(p.getCode(),interval).orElseThrow(()->new IllegalArgumentException("Select a configured billing interval."));base=price.getPrice();currency=price.getCurrency();}
   else if(type==PromotionPurchaseType.AI_CREDIT_PACK){var pack=packs.findByCodeIgnoreCase(request.creditPackCode()).orElseThrow(()->new IllegalArgumentException("Select a credit pack."));if(!pack.isActive())throw new IllegalArgumentException("Credit pack is inactive.");base=pack.getPriceAmount();currency=pack.getCurrency();}
   eligibility(c,ws,type,plan,interval,currency,null);var reduction=discount(c,base);var payable=base.subtract(reduction).setScale(2,RoundingMode.HALF_UP);
   if(type!=PromotionPurchaseType.DIRECT&&payable.signum()<=0)throw new IllegalArgumentException("A zero-value offer requires plan access or trial redemption, not a payment.");
   Map<String,Object> out=new LinkedHashMap<>();out.put("valid",true);out.put("promotionName",c.getName());out.put("promotionType",c.getPromotionType());out.put("baseAmount",base);out.put("discountAmount",reduction);out.put("finalAmount",payable);out.put("bonusCredits",c.getBonusAiCredits()==null?BigDecimal.ZERO:c.getBonusAiCredits());out.put("expiresAt",c.getEndsAt());out.put("userSafeMessage",type==PromotionPurchaseType.DIRECT?"Eligible for direct redemption.":"Eligible. Terms are recalculated when checkout is initialized.");return out;
  }catch(IllegalArgumentException ex){return Map.of("valid",false,"userSafeMessage",ex.getMessage());}
 }
 public void apply(BillingPaymentIntent intent,String code,User user){
  BigDecimal base=intent.getExpectedAmount().setScale(2,RoundingMode.HALF_UP);intent.setBaseAmountBeforeDiscount(base);intent.setDiscountAmount(BigDecimal.ZERO.setScale(2));intent.setAmountAfterDiscount(base);
  if(code==null||code.isBlank())return;
  if(intent.getPromotionId()!=null)throw new IllegalArgumentException("One promotion per payment intent is supported.");
  lockWorkspace(intent.getWorkspace().getId());var c=lock(byCode(code).getId());
  eligibility(c,intent.getWorkspace().getId(),PromotionPurchaseType.valueOf(intent.getPurchaseType().name()),intent.getPlan()==null?null:intent.getPlan().getId(),intent.getBillingInterval(),intent.getCurrency(),intent.getId());
  BigDecimal reduction=discount(c,base);BigDecimal payable=base.subtract(reduction).setScale(2,RoundingMode.HALF_UP);if(payable.signum()<=0)throw new IllegalArgumentException("Zero-value checkout is not supported. Use a free-trial or plan-access promotion.");
  intent.setPromotionId(c.getId());intent.setPromotionCodeSnapshot(c.getCode());intent.setPromotionNameSnapshot(c.getName());intent.setPromotionTypeSnapshot(c.getPromotionType().name());intent.setPromotionValueSnapshot(c.getPromotionType()==PromotionType.PERCENTAGE_DISCOUNT?c.getPercentageValue():c.getFixedAmount());intent.setDiscountAmount(reduction);intent.setAmountAfterDiscount(payable);intent.setBonusAiCreditsSnapshot(c.getBonusAiCredits());intent.setExpectedAmount(payable);intent.setTotalAmount(payable);
  OffsetDateTime expiry=now().plusMinutes(30);if(intent.getExpiresAt()!=null&&intent.getExpiresAt().isBefore(expiry))expiry=intent.getExpiresAt();if(c.getEndsAt().isBefore(expiry))expiry=c.getEndsAt();intent.setExpiresAt(expiry);
  // Persist the intent before its normalized redemption FK, in the same transaction.
  em.persist(intent);em.flush();
  jdbc.update("insert into promotion_redemptions(id,promotion_id,workspace_id,user_id,payment_intent_id,status,reserved_at,expires_at,discount_amount,currency,snapshot_json,idempotency_key) values(?,?,?,?,?,'RESERVED',?,?,?,?,cast(? as jsonb),?)",UUID.randomUUID(),c.getId(),intent.getWorkspace().getId(),user.getId(),intent.getId(),now(),expiry,reduction,intent.getCurrency(),snapshot(c),"PAYMENT:"+intent.getId());
  audit.record(user.getId(),"USER",intent.getWorkspace(),null,AuditEventType.PROMOTION_RESERVED,"BillingPaymentIntent",intent.getId(),encode(Map.of("code",c.getCode(),"discount",reduction)));
 }
 private String snapshot(PromotionCampaign c){return responseTerms(c).toString();}
 private com.fasterxml.jackson.databind.node.ObjectNode responseTerms(PromotionCampaign c){
  var n=json.createObjectNode();n.put("code",c.getCode());n.put("name",c.getName());n.put("type",c.getPromotionType().name());n.put("bonus",c.getBonusAiCredits()==null?BigDecimal.ZERO:c.getBonusAiCredits());n.put("newCustomersOnly",c.isNewCustomersOnly());n.put("firstPaidSubscriptionOnly",c.isFirstPaidSubscriptionOnly());if(c.getCreditExpiresAt()!=null)n.put("creditExpiresAt",c.getCreditExpiresAt().toString());if(c.getCreditValidityDays()!=null)n.put("creditValidityDays",c.getCreditValidityDays());if(c.getAccessPlanId()!=null)n.put("accessPlanId",c.getAccessPlanId().toString());if(c.getAccessDays()!=null)n.put("accessDays",c.getAccessDays());return n;
 }
 public void releaseFailed(BillingPaymentIntent intent){if(intent.getPromotionId()!=null)jdbc.update("update promotion_redemptions set status='RELEASED',released_at=? where payment_intent_id=? and status='RESERVED'",now(),intent.getId());}
 public void reserveRetry(BillingPaymentIntent intent){
  if(intent.getPromotionId()==null)return;lockWorkspace(intent.getWorkspace().getId());var c=lock(intent.getPromotionId());
  var rows=jdbc.queryForList("select status from promotion_redemptions where payment_intent_id=?",intent.getId());if(rows.isEmpty())throw new IllegalStateException("Promotion reservation is missing.");if("RESERVED".equals(rows.getFirst().get("status")))return;
  if(intent.getExpiresAt()==null||!intent.getExpiresAt().isAfter(now()))throw new IllegalStateException("Promotion quote has expired. Initialize a new checkout.");
  eligibility(c,intent.getWorkspace().getId(),PromotionPurchaseType.valueOf(intent.getPurchaseType().name()),intent.getPlan()==null?null:intent.getPlan().getId(),intent.getBillingInterval(),intent.getCurrency(),intent.getId());
  jdbc.update("update promotion_redemptions set status='RESERVED',released_at=null where payment_intent_id=?",intent.getId());
 }
 public boolean settle(BillingPaymentIntent intent,PaymentAttempt attempt,UUID actor){
  if(intent.getPromotionId()==null)return true;lockWorkspace(intent.getWorkspace().getId());lock(intent.getPromotionId());
  var row=jdbc.queryForMap("select *,snapshot_json::text as terms from promotion_redemptions where payment_intent_id=?",intent.getId());if("REDEEMED".equals(row.get("status")))return true;
  com.fasterxml.jackson.databind.JsonNode terms;try{terms=json.readTree((String)row.get("terms"));}catch(Exception e){throw new IllegalStateException("Invalid promotion snapshot",e);}
  boolean eligible="RESERVED".equals(row.get("status"))&&intent.getExpiresAt().isAfter(now());
  try{firstCustomer(intent.getWorkspace().getId(),terms.path("newCustomersOnly").asBoolean(),terms.path("firstPaidSubscriptionOnly").asBoolean(),intent.getId());}catch(IllegalArgumentException ex){eligible=false;}
  if(!eligible){jdbc.update("update promotion_redemptions set status='REQUIRES_REVIEW' where payment_intent_id=?",intent.getId());audit.record(actor,"SYSTEM",intent.getWorkspace(),null,AuditEventType.PROMOTION_REVIEW_REQUIRED,"BillingPaymentIntent",intent.getId(),"{}");return false;}
  UUID lot=null;BigDecimal bonus=terms.path("bonus").decimalValue();if(bonus.signum()>0)lot=credits.grantPromotional(intent.getWorkspace().getId(),bonus,creditExpiry(terms),"PROMOTION",(UUID)row.get("id"),intent.getPromotionId(),"PROMOTION:"+row.get("id"),intent.getInitiatedBy());
  jdbc.update("update promotion_redemptions set status='REDEEMED',redeemed_at=?,ai_credit_grant_id=? where payment_intent_id=?",now(),lot,intent.getId());
  audit.record(actor,"USER",intent.getWorkspace(),null,AuditEventType.PROMOTION_REDEEMED,"BillingPaymentIntent",intent.getId(),encode(Map.of("code",intent.getPromotionCodeSnapshot())));return true;
 }
 private OffsetDateTime creditExpiry(com.fasterxml.jackson.databind.JsonNode terms){if(terms.has("creditExpiresAt"))return OffsetDateTime.parse(terms.get("creditExpiresAt").asText());if(terms.has("creditValidityDays"))return now().plusDays(terms.get("creditValidityDays").asInt());return null;}
 public Map<String,Object> redeem(UUID ws,String code,String key,User user){
  lockWorkspace(ws);if(key==null||!key.matches("[A-Za-z0-9._:-]{1,180}"))throw new IllegalArgumentException("A valid Idempotency-Key is required.");var c=lock(byCode(code).getId());
  var prior=jdbc.queryForList("select id,promotion_id,status from promotion_redemptions where workspace_id=? and idempotency_key=?",ws,key);if(!prior.isEmpty()){if(!c.getId().equals(prior.getFirst().get("promotion_id")))throw new IllegalArgumentException("Idempotency key belongs to another promotion.");return prior.getFirst();}
  eligibility(c,ws,PromotionPurchaseType.DIRECT,null,null,c.getCurrency(),null);var terms=responseTerms(c);UUID id=UUID.randomUUID();
  jdbc.update("insert into promotion_redemptions(id,promotion_id,workspace_id,user_id,status,reserved_at,snapshot_json,idempotency_key) values(?,?,?,?,'RESERVED',?,cast(? as jsonb),?)",id,c.getId(),ws,user.getId(),now(),terms.toString(),key);
  UUID lot=null,grant=null;
  if(c.getPromotionType()==PromotionType.BONUS_AI_CREDITS)lot=credits.grantPromotional(ws,c.getBonusAiCredits(),creditExpiry(terms),"PROMOTION",id,c.getId(),"PROMOTION:"+id,user);
  else if(c.getPromotionType()==PromotionType.PLAN_ACCESS||c.getPromotionType()==PromotionType.FREE_TRIAL){var plan=plans.findById(c.getAccessPlanId()).orElseThrow();grant=complimentary.grant(new ComplimentaryAccessService.GrantRequest(ws,null,plan.getCode(),ComplimentaryAccessType.PROMOTIONAL,"Promotion "+c.getCode(),now(),now().plusDays(c.getAccessDays())),user).getId();}
  else throw new IllegalArgumentException("This campaign requires a paid checkout.");
  jdbc.update("update promotion_redemptions set status='REDEEMED',redeemed_at=?,ai_credit_grant_id=?,complimentary_grant_id=? where id=?",now(),lot,grant,id);
  audit.record(user.getId(),"USER",em.find(Workspace.class,ws),null,AuditEventType.PROMOTION_REDEEMED,"PromotionRedemption",id,encode(Map.of("code",c.getCode())));return Map.of("id",id,"status","REDEEMED","promotionCode",c.getCode());
 }
 public org.springframework.data.domain.Page<Map<String,Object>> redemptions(UUID workspace,org.springframework.data.domain.Pageable page){
  // Histories grow independently of campaign count. Bound the query in SQL rather than
  // returning a silent fixed-size truncation that makes older redemptions inaccessible.
  String where=workspace==null?"":" where workspace_id=?";
  var args=new ArrayList<Object>();if(workspace!=null)args.add(workspace);
  long total=count("select count(*) from promotion_redemptions"+where,args.toArray());
  int size=Math.min(100,page.getPageSize());args.add(size);args.add(page.getOffset());
  var content=jdbc.queryForList("select id,promotion_id,workspace_id,user_id,payment_intent_id,subscription_id,ai_credit_grant_id,complimentary_grant_id,status,reserved_at,expires_at,redeemed_at,released_at,discount_amount,currency,snapshot_json::text as snapshot from promotion_redemptions"+where+" order by reserved_at desc,id limit ? offset ?",args.toArray());
  return new org.springframework.data.domain.PageImpl<>(content,org.springframework.data.domain.PageRequest.of(page.getPageNumber(),size),total);
 }
 public void review(BillingPaymentIntent intent){if(intent.getPromotionId()!=null)jdbc.update("update promotion_redemptions set status='REQUIRES_REVIEW' where payment_intent_id=? and status<>'REDEEMED'",intent.getId());}
 public void attachSubscription(BillingPaymentIntent intent,UUID subscription){if(intent.getPromotionId()!=null)jdbc.update("update promotion_redemptions set subscription_id=? where payment_intent_id=? and status='REDEEMED'",subscription,intent.getId());}
 public void maintain(){jdbc.update("update promotion_campaigns set status='ACTIVE',updated_at=? where status='SCHEDULED' and starts_at<=? and ends_at>?",now(),now(),now());jdbc.update("update promotion_campaigns set status='ENDED',updated_at=? where status in ('ACTIVE','SCHEDULED') and ends_at<=?",now(),now());jdbc.update("update promotion_redemptions set status='EXPIRED',released_at=? where status='RESERVED' and payment_intent_id is not null and expires_at<=?",now(),now());}
}
