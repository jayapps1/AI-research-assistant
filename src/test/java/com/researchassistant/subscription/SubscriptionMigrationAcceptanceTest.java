package com.researchassistant.subscription;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import java.sql.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

/** These tests only accept explicitly named disposable databases; no clean/drop is performed. */
class SubscriptionMigrationAcceptanceTest {
    String url(String name){String value=System.getenv(name);assertThat(value).as("Explicit disposable database URL").isNotBlank();assertThat(value).contains("research_subscription_sprint6_");return value;}
    String username(){return System.getenv().getOrDefault("TEST_DATABASE_USERNAME","phase6");}
    String password(){return System.getenv().getOrDefault("TEST_DATABASE_PASSWORD","");}
    Flyway flyway(String url,String target){var config=Flyway.configure().dataSource(url,username(),password()).locations("filesystem:src/main/resources/db/migration").cleanDisabled(true);if(target!=null)config.target(target);return config.load();}
    @Test void cleanDatabaseMigratesAndValidatesThroughActualHighestVersion() throws Exception {
        String url=url("SPRINT6_FRESH_DATABASE_URL");var flyway=flyway(url,null);flyway.migrate();flyway.validate();
        try(var connection=DriverManager.getConnection(url,username(),password());var s=connection.createStatement();var rs=s.executeQuery("select version from flyway_schema_history where success and version is not null order by installed_rank desc limit 1")){assertThat(rs.next()).isTrue();assertThat(rs.getString(1)).isEqualTo("93");}
    }
    @Test void subscriptionUpgradePreservesFinancialAccessAndWalletRecords() throws Exception {
        String url=url("SPRINT6_UPGRADE_DATABASE_URL");var before=flyway(url,"90");before.migrate();
        UUID user=UUID.randomUUID(),workspace=UUID.randomUUID(),sub=UUID.randomUUID(),payment=UUID.randomUUID(),wallet=UUID.randomUUID();
        try(var connection=DriverManager.getConnection(url,username(),password())){
            connection.setAutoCommit(false);
            update(connection,"insert into users(id,email,first_name,last_name,status) values(?,?,?,'Fixture','ACTIVE')",user,"migration-"+user+"@example.test","Upgrade");
            update(connection,"insert into workspaces(id,owner_id,name,type) values(?,?,?,'PERSONAL')",workspace,user,"Pre-sprint subscription fixture");
            update(connection,"insert into workspace_subscriptions(id,workspace_id,plan_id,status,billing_interval,starts_at,current_period_start,current_period_end,auto_renew,access_source) select ?,?,id,'ACTIVE','MONTHLY',current_timestamp,current_timestamp,current_timestamp+interval '1 month',true,'PAID' from subscription_plans where code='STUDENT'",sub,workspace);
            update(connection,"insert into payment_transactions(id,workspace_id,initiated_by,provider,environment,internal_reference,type,status,amount,currency,plan_code,billing_interval,initiated_at,verified_at,completed_at) values(?,?,?,'PAYSTACK','TEST',?,'SUBSCRIPTION_PURCHASE','SUCCESS',50,'GHS','STUDENT','MONTHLY',current_timestamp,current_timestamp,current_timestamp)",payment,workspace,user,"MIGRATION_"+payment);
            update(connection,"insert into ai_credit_wallets(id,workspace_id,purchased_balance,promotional_balance,reserved_balance) values(?,?,1000,100,0)",wallet,workspace);
            connection.commit();
        }
        var after=flyway(url,null);after.migrate();after.validate();
        try(var connection=DriverManager.getConnection(url,username(),password())){
            assertThat(number(connection,"select count(*) from workspaces where id='"+workspace+"'")).isEqualTo(1);
            assertThat(number(connection,"select count(*) from workspace_subscriptions s join subscription_plans p on p.id=s.plan_id where s.id='"+sub+"' and p.code='STUDENT' and s.status='ACTIVE' and not s.auto_renew and s.renewal_mode='MANUAL'")).isEqualTo(1);
            assertThat(number(connection,"select amount from payment_transactions where id='"+payment+"' and status='SUCCESS' and environment='TEST'")).isEqualTo(50);
            assertThat(number(connection,"select purchased_balance from ai_credit_wallets where id='"+wallet+"'")).isEqualTo(1000);
            assertThat(number(connection,"select promotional_balance from ai_credit_wallets where id='"+wallet+"'")).isEqualTo(100);
        }
    }
    void update(Connection connection,String sql,Object...args) throws SQLException {try(var statement=connection.prepareStatement(sql)){for(int n=0;n<args.length;n++)statement.setObject(n+1,args[n]);assertThat(statement.executeUpdate()).isEqualTo(1);}}
    long number(Connection connection,String sql) throws SQLException {try(var s=connection.createStatement();var r=s.executeQuery(sql)){assertThat(r.next()).isTrue();return r.getLong(1);}}
}
