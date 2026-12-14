package com.researchassistant.subscription;

import com.researchassistant.usage.*;
import com.researchassistant.identity.entity.*;
import com.researchassistant.identity.repository.UserRepository;
import com.researchassistant.workspace.entity.*;
import com.researchassistant.workspace.repository.WorkspaceRepository;
import com.researchassistant.publicsite.service.PublicPricingService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {"app.document.processing.auto-process-after-upload=false", "app.document.storage.local-directory=target/sprint1-documents"})
@Transactional
class SubscriptionFoundationIntegrationTests {
    @Autowired com.researchassistant.document.service.DocumentService documents;
    @Autowired JdbcTemplate jdbc;
    @Autowired SubscriptionPlanRepository plans;
    @Autowired SubscriptionPlanPriceRepository prices;
    @Autowired PlanEntitlementRepository entitlements;
    @Autowired EntitlementService effective;
    @Autowired FreeSubscriptionProvisioningService provision;
    @Autowired QuotaService quotas;
    @Autowired UsageAggregationService usage;
    @Autowired UserRepository users;
    @Autowired WorkspaceRepository workspaces;
    @Autowired ComplimentaryAccessGrantRepository grants;
    @Autowired PublicPricingService pricing;

    Workspace workspace() {
        var u=new User(); u.setEmail("sprint1-"+UUID.randomUUID()+"@example.test"); u.setFirstName("Sprint");u.setLastName("One");u.setStatus(UserStatus.ACTIVE);u=users.saveAndFlush(u);
        var w=new Workspace();w.setName("Disposable Sprint 1");w.setOwner(u);w.setType(WorkspaceType.PERSONAL);return workspaces.saveAndFlush(w);
    }
    void grant(Workspace w,String code) {
        var g=new ComplimentaryAccessGrant();g.setWorkspace(w);g.setPlan(plans.findByCodeIgnoreCase(code).orElseThrow());g.setScope(ComplimentaryGrantScope.WORKSPACE);g.setType(ComplimentaryAccessType.TESTER_ACCESS);g.setReason("Sprint 1 acceptance");g.setGrantedBy(w.getOwner());grants.saveAndFlush(g);
    }
    UUID project(Workspace w) {
        UUID id=UUID.randomUUID();jdbc.update("insert into research_projects(id,workspace_id,title,status,created_by,version) values(?,?,?,'ACTIVE',?,0)",id,w.getId(),"Disposable",w.getOwner().getId());return id;
    }
    void source(UUID project,Workspace w,int number) {
        jdbc.update("insert into documents(id,project_id,document_number,document_code,title,type,status,created_by,academic_role) values(?,?,?,?,?,'TEXT','READY',?,'RESEARCH_SOURCE')",UUID.randomUUID(),project,number,"DOC-"+number,"Source",w.getOwner().getId());
    }
    @Test void canonicalConfigurationAndPublicPricing() {
        String[] codes={"FREE","STUDENT","PRO","INSTITUTION"};String[] names={"Basic","Student Companion","Platinum Researcher","Institution"};
        for(int i=0;i<codes.length;i++)assertEquals(names[i],plans.findByCodeIgnoreCase(codes[i]).orElseThrow().getName());
        for(String code:List.of("FREE","STUDENT","PRO")) {
            var p=plans.findByCodeIgnoreCase(code).orElseThrow();var rows=prices.findAllByPlanIdAndActiveTrue(p.getId());
            for(var price:rows) {
                long expected=code.equals("FREE")?0:code.equals("STUDENT")?(price.getBillingInterval()==BillingInterval.YEARLY?500:50):(price.getBillingInterval()==BillingInterval.YEARLY?1500:150);
                assertEquals(0,price.getPrice().compareTo(java.math.BigDecimal.valueOf(expected)));assertEquals("GHS",price.getCurrency());
                assertEquals(p.getId(),price.getPlan().getId()); // intervals share the same entitlement owner
            }
        }
        var publicPlans=pricing.getPublicPricing();assertTrue(publicPlans.stream().noneMatch(p->p.code().equals("INSTITUTION")));
        for(var p:publicPlans) assertEquals(plans.findByCodeIgnoreCase(p.code()).orElseThrow().isFeatured(),p.featured());
    }
    @Test void provisionBasicAndCapacityAcrossPlansAndWorkspaces() {
        for(String code:List.of("FREE","STUDENT","PRO")) {
            var w=workspace();var id=w.getId();var sub=provision.ensureFreeSubscription(id);assertEquals("FREE",sub.getPlan().getCode());
            if(!code.equals("FREE"))grant(w,code);
            assertEquals(code,effective.effectivePlan(id).getCode());
            int projects=code.equals("FREE")?1:code.equals("STUDENT")?5:25;
            int sources=code.equals("FREE")?5:code.equals("STUDENT")?20:30;
            long credits=code.equals("FREE")?50:code.equals("STUDENT")?650:2500;
            assertEquals(credits,effective.getLimit(id,PlanFeature.AI_GENERATION_CREDITS_MONTHLY));
            assertEquals((code.equals("FREE")?2:code.equals("STUDENT")?10:50)*1024L*1024*1024,effective.getLimit(id,PlanFeature.STORAGE));
            UUID first=null;
            for(int i=0;i<projects;i++){quotas.requireWithinQuota(id,PlanFeature.PROJECT_CREATION,UsageMetricType.PROJECT_COUNT,1);var p=project(w);if(first==null)first=p;}
            assertThrows(QuotaExceededException.class,()->quotas.requireWithinQuota(id,PlanFeature.PROJECT_CREATION,UsageMetricType.PROJECT_COUNT,1));
            for(int i=1;i<=sources;i++){quotas.requireWithinQuota(id,PlanFeature.DOCUMENT_COUNT,UsageMetricType.DOCUMENT_COUNT,1);source(first,w,i);}
            if(!code.equals("PRO"))assertThrows(QuotaExceededException.class,()->quotas.requireWithinQuota(id,PlanFeature.DOCUMENT_COUNT,UsageMetricType.DOCUMENT_COUNT,1));
            else assertNull(effective.getLimit(id,PlanFeature.DOCUMENT_COUNT));
            jdbc.update("update documents set status='ARCHIVED' where project_id=? and document_number=1",first);
            quotas.requireWithinQuota(id,PlanFeature.DOCUMENT_COUNT,UsageMetricType.DOCUMENT_COUNT,1);
            jdbc.update("update research_projects set status='ARCHIVED' where id=?",first);
            quotas.requireWithinQuota(id,PlanFeature.PROJECT_CREATION,UsageMetricType.PROJECT_COUNT,1);
            sub.setCurrentPeriodEnd(sub.getCurrentPeriodEnd().plusMonths(1));
            assertEquals(sources-1,usage.usage(id,UsageMetricType.DOCUMENT_COUNT,null,null,null));
            var other=workspace();assertEquals(0,usage.usage(other.getId(),UsageMetricType.DOCUMENT_COUNT,null,null,null));assertEquals(0,usage.usage(other.getId(),UsageMetricType.STORAGE_BYTES,null,null,null));assertEquals(0,usage.usage(other.getId(),UsageMetricType.PROJECT_COUNT,null,null,null));
        }
    }
    @Test void retainedStorageAndTemporaryExclusion() {
        var w=workspace();
        for(String state:List.of("AVAILABLE","TRASHED","PENDING","FAILED","DELETED")) {
            jdbc.update("insert into storage_objects(id,owner_user_id,workspace_id,provider,category,storage_key,stored_filename,size_bytes,status) values(?,?,?,'LOCAL','IMAGE',?,'asset.png',100,?)",UUID.randomUUID(),w.getOwner().getId(),w.getId(),UUID.randomUUID().toString(),state);
        }
        jdbc.update("insert into storage_objects(id,owner_user_id,workspace_id,provider,category,storage_key,stored_filename,size_bytes,status) values(?,?,?,'LOCAL','IMAGE',?,'temp.png',999,'AVAILABLE')",UUID.randomUUID(),w.getOwner().getId(),w.getId(),"projects/x/temporary-visuals/"+UUID.randomUUID());
        assertEquals(300,usage.usage(w.getId(),UsageMetricType.STORAGE_BYTES,null,null,null));
    }
    @Test void basicUploadVersionsAndArchiveUseLogicalSourceSlots() {
        var w=workspace();provision.ensureFreeSubscription(w.getId());var p=project(w);
        jdbc.update("insert into workspace_memberships(id,workspace_id,user_id,role,status) values(?,?,?,'OWNER','ACTIVE')",UUID.randomUUID(),w.getId(),w.getOwner().getId());
        jdbc.update("insert into project_memberships(id,project_id,user_id,role,status) values(?,?,?,'LEAD','ACTIVE')",UUID.randomUUID(),p,w.getOwner().getId());
        var file=new org.springframework.mock.web.MockMultipartFile("file","source.txt","text/plain","Valid research source content.".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        UUID last=null;
        for(int n=0;n<5;n++)last=documents.uploadDocument(p,w.getOwner(),file,"Source "+n).id();
        assertEquals(5,usage.usage(w.getId(),UsageMetricType.DOCUMENT_COUNT,null,null,null));
        assertThrows(QuotaExceededException.class,()->documents.uploadDocument(p,w.getOwner(),file,"Sixth"));
        var id=last;
        assertDoesNotThrow(()->documents.uploadVersion(id,w.getOwner(),file));
        assertEquals(5,usage.usage(w.getId(),UsageMetricType.DOCUMENT_COUNT,null,null,null));
        assertEquals(6*file.getSize(),usage.usage(w.getId(),UsageMetricType.STORAGE_BYTES,null,null,null));
        documents.archiveDocument(id,w.getOwner());
        assertEquals(4,usage.usage(w.getId(),UsageMetricType.DOCUMENT_COUNT,null,null,null));
        assertEquals(6*file.getSize(),usage.usage(w.getId(),UsageMetricType.STORAGE_BYTES,null,null,null));
        assertDoesNotThrow(()->documents.uploadDocument(p,w.getOwner(),file,"Replacement"));
    }

}
