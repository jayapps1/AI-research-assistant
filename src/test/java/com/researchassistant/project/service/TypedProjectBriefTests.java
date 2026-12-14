package com.researchassistant.project.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.project.dto.*;
import com.researchassistant.project.entity.*;
import com.researchassistant.identity.dto.CreateUserRequest;
import com.researchassistant.identity.repository.UserRepository;
import com.researchassistant.identity.service.UserService;
import com.researchassistant.workspace.service.PersonalWorkspaceService;
import jakarta.persistence.EntityManager;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties={"app.security.jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "app.security.credentials.encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="})
@Transactional
class TypedProjectBriefTests {
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
    @Autowired ResearchProjectService projects; @Autowired UserService users;
    @Autowired UserRepository userRepository; @Autowired PersonalWorkspaceService workspaces; @Autowired EntityManager entities;
    final ObjectMapper json=new ObjectMapper().findAndRegisterModules();
    @Test void simpleDetailsSaveReloadUpdateRemoveAndStayInTheirOwnProject() throws Exception {
        var u=users.createUser(new CreateUserRequest("simple-brief-"+UUID.randomUUID()+"@example.test","Password@123","Simple","Fixture","en"));
        var user=userRepository.findById(u.id()).orElseThrow();var workspace=workspaces.ensurePersonalWorkspace(user).getId();
        com.researchassistant.subscription.SubscriptionTestAccess.grantResearcher(jdbc, workspace);
        var request=json.readValue("""
                {"title":"Simple project facts","workspaceType":"ACADEMIC_PROJECT","projectType":"SOFTWARE_SYSTEM_DEVELOPMENT",
                "projectBrief":{"customDetails":[{"label":"Programming Language","value":"Java"},{"label":"Frontend","value":"React"},
                 {"label":"Backend Framework","value":"Spring Boot"},{"label":"Database","value":"PostgreSQL"}]}}
                """,CreateResearchProjectRequest.class);
        var a=projects.createProject(workspace,user,request);
        var b=projects.createProject(workspace,user,json.readValue("{\"title\":\"No additional details\"}",CreateResearchProjectRequest.class));
        entities.flush();entities.clear();
        var saved=projects.getProject(a.id(),user).projectBrief();
        assertThat(saved.customDetails()).extracting(ProjectBriefDto.Detail::value).containsExactly("Java","React","Spring Boot","PostgreSQL");
        assertThat(ProjectBriefContext.summary(saved,"SYSTEM_DESIGN")).contains("Java","React","Spring Boot","PostgreSQL");
        var edited=json.valueToTree(saved);
        var fields=(com.fasterxml.jackson.databind.node.ArrayNode)edited.get("customDetails");
        fields.remove(0);
        ((com.fasterxml.jackson.databind.node.ObjectNode)fields.get(2)).put("label","Primary Database").put("value","ClickHouse");
        ((com.fasterxml.jackson.databind.node.ObjectNode)fields.get(2)).putArray("values").add("ClickHouse");
        projects.updateProjectBrief(a.id(),user,json.treeToValue(edited,ProjectBriefDto.class));entities.flush();entities.clear();
        var updated=projects.getProject(a.id(),user).projectBrief();
        assertThat(updated.customDetails()).hasSize(3);assertThat(updated.getContextSummary()).contains("Primary Database","ClickHouse").doesNotContain("Programming Language","PostgreSQL");
        var other=projects.getProject(b.id(),user).projectBrief();
        assertThat(other==null||other.customDetails().isEmpty()).isTrue();
        assertThat(other==null?"":other.getContextSummary()).doesNotContain("Java","React","Spring Boot","PostgreSQL","ClickHouse");
        projects.updateProjectBrief(a.id(),user,json.readValue("{\"customDetails\":[]}",ProjectBriefDto.class));entities.flush();entities.clear();
        assertThat(projects.getProject(a.id(),user).projectBrief().customDetails()).isEmpty();
    }
    @ParameterizedTest @EnumSource(AcademicProjectType.class)
    void arbitraryTypedFieldsPersistEditRenameDeleteReorderWithStableKeysForEveryProjectType(AcademicProjectType kind) throws Exception {
        var u=users.createUser(new CreateUserRequest("custom-brief-"+UUID.randomUUID()+"@example.test","Password@123","Custom","Fixture","en"));
        var user=userRepository.findById(u.id()).orElseThrow();var workspace=workspaces.ensurePersonalWorkspace(user).getId();
        com.researchassistant.subscription.SubscriptionTestAccess.grantResearcher(jdbc, workspace);
        var payload=json.readTree("""
                {"title":"Arbitrary custom brief","description":"A project with user-defined context and decisions","workspaceType":"ACADEMIC_PROJECT","projectType":"SOFTWARE_SYSTEM_DEVELOPMENT",
                 "projectBrief":{"customFields":[
                   {"label":"Fire Appliance Type","values":["Water Tender"],"category":"RESOURCE","status":"PREFERRED"},
                   {"label":"Programming Languages","type":"MULTI_VALUE","values":[" Java ","Python","Java",""],"status":"PLANNED"},
                   {"label":"Study Population","value":"Farmers","category":"METHOD","status":"CONFIRMED"},
                   {"label":"Unknown Draft Field","value":""}]}}
                """);
        ((com.fasterxml.jackson.databind.node.ObjectNode)payload).put("projectType",kind.name());
        var request=json.treeToValue(payload,CreateResearchProjectRequest.class);
        var created=projects.createProject(workspace,user,request);entities.flush();entities.clear();
        var brief=projects.getProject(created.id(),user).projectBrief();
        assertThat(brief.customDetails()).hasSize(4);
        var appliance=brief.customDetails().getFirst();assertThat(appliance.fieldKey()).isNotBlank();
        assertThat(appliance.category()).isEqualTo("RESOURCE");assertThat(appliance.status()).isEqualTo(ProjectBriefDto.FieldStatus.PREFERRED);
        assertThat(brief.customDetails().get(1).values()).containsExactly("Java","Python");
        assertThat(brief.getContextSummary()).contains("Fire Appliance Type","Water Tender","PREFERRED","Farmers").doesNotContain("Unknown Draft Field");
        var edited=json.valueToTree(brief);
        var custom=(com.fasterxml.jackson.databind.node.ArrayNode)edited.get("customDetails");
        ((com.fasterxml.jackson.databind.node.ObjectNode)custom.get(0)).put("label","Emergency Vehicle Type").put("status","CONFIRMED");
        var first=custom.remove(0);custom.remove(2);custom.add(first);
        var next=json.treeToValue(edited,ProjectBriefDto.class);projects.updateProjectBrief(created.id(),user,next);entities.flush();entities.clear();
        var reloaded=projects.getProject(created.id(),user).projectBrief();
        assertThat(reloaded.customDetails()).hasSize(3);
        assertThat(reloaded.customDetails().getLast().fieldKey()).isEqualTo(appliance.fieldKey());
        assertThat(reloaded.customDetails().getLast().label()).isEqualTo("Emergency Vehicle Type");
        assertThat(reloaded.customDetails().getLast().status()).isEqualTo(ProjectBriefDto.FieldStatus.CONFIRMED);
        assertThat(reloaded.customDetails().getFirst().type()).isEqualTo(ProjectBriefDto.FieldType.MULTI_VALUE);
    }
    @Test void typedValuesOptionsDraftsAndConflictsBehaveIdenticallyAcrossJsonMappers() throws Exception {
        String payload="""
                {"projectContext":"Ghana","customFields":[
                  {"label":"Location","value":"Kenya"},
                  {"label":"Analysis Software","type":"SINGLE_SELECT","values":["SPSS"],"options":["SPSS","R"]},
                  {"label":"Sample Size","type":"NUMBER","value":"120"},
                  {"label":"Study Date","type":"DATE","value":"2026-12-04"},
                  {"label":"Consent Required","type":"BOOLEAN","value":"true"},
                  {"label":"Protocol","type":"URL","value":"https://example.test/protocol"},
                  {"label":"Draft","value":""}]}
                """;
        var brief=json.readValue(payload,ProjectBriefDto.class);
        var http=tools.jackson.databind.json.JsonMapper.builder().build();
        var roundtrip=http.readValue(json.writeValueAsString(brief),ProjectBriefDto.class);
        assertThat(roundtrip).isEqualTo(brief);
        assertThat(ProjectBriefDto.from(brief.toValue())).isEqualTo(brief);
        assertThat(brief.getConflicts()).singleElement().asString().contains("Ghana","Kenya");
        assertThat(brief.getContextSummary()).doesNotContain("Draft:");
        try(var validators=Validation.buildDefaultValidatorFactory()) {
            assertThat(validators.getValidator().validate(brief)).isEmpty();
            var invalid=json.readValue("{\"customFields\":[{\"label\":\"Wrong Number\",\"type\":\"NUMBER\",\"value\":\"abc\"}]}",ProjectBriefDto.class);
            assertThat(validators.getValidator().validate(invalid)).isNotEmpty();
            var duplicate=json.readValue("{\"customFields\":[{\"label\":\"Database\",\"value\":\"A\"},{\"label\":\" Database \",\"value\":\"B\"}]}",ProjectBriefDto.class);
            assertThat(validators.getValidator().validate(duplicate)).isNotEmpty();
        }
        var context=json.readValue("{\"customFields\":[{\"label\":\"Programming Language\",\"value\":\"Java\",\"category\":\"TECHNOLOGY\",\"status\":\"IMPLEMENTED\"}]}",ProjectBriefDto.class);
        assertThat(ProjectBriefContext.summary(context,"PROBLEM_STATEMENT")).doesNotContain("Java");
        assertThat(ProjectBriefContext.summary(context,"SYSTEM_DESIGN")).contains("Java","IMPLEMENTED");
    }
}
