package com.researchassistant.subscription;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/** Explicit paid access for tests whose subject is collaboration or cross-project isolation. */
public final class SubscriptionTestAccess {
    private SubscriptionTestAccess() {}
    public static void grantResearcher(JdbcTemplate jdbc, UUID workspaceId) {
        int inserted = jdbc.update("""
                insert into complimentary_access_grants(id,scope,workspace_id,plan_id,type,status,reason,granted_by,starts_at)
                select gen_random_uuid(),'WORKSPACE',w.id,p.id,'TESTER_ACCESS','ACTIVE','Collaboration/isolation test fixture',w.owner_id,CURRENT_TIMESTAMP
                from workspaces w cross join subscription_plans p where w.id=? and p.code='PRO'
                """,workspaceId);
        if (inserted != 1) {
            throw new IllegalStateException("Expected one complimentary fixture grant; flush the workspace before granting access.");
        }
    }
}
