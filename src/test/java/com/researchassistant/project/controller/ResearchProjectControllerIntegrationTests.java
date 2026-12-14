package com.researchassistant.project.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.identity.dto.AuthTokenResponse;
import com.researchassistant.identity.dto.CreateUserRequest;
import com.researchassistant.identity.dto.UserResponse;
import com.researchassistant.identity.service.UserService;
import com.researchassistant.analysis.entity.ResearchReportTemplate;
import com.researchassistant.analysis.entity.ResearchReportType;
import com.researchassistant.analysis.repository.ResearchReportTemplateRepository;
import com.researchassistant.project.dto.ResearchProjectResponse;
import com.researchassistant.project.entity.AcademicProjectType;
import com.researchassistant.project.entity.AcademicWorkspaceType;
import com.researchassistant.project.entity.ProjectMembership;
import com.researchassistant.project.entity.ProjectMembershipStatus;
import com.researchassistant.project.entity.ProjectRole;
import com.researchassistant.project.entity.ResearchProject;
import com.researchassistant.project.entity.ResearchProjectStatus;
import com.researchassistant.project.repository.ProjectMembershipRepository;
import com.researchassistant.project.repository.ResearchProjectRepository;
import com.researchassistant.workspace.dto.WorkspaceResponse;
import com.researchassistant.workspace.entity.WorkspaceMembership;
import com.researchassistant.workspace.entity.WorkspaceMembershipStatus;
import com.researchassistant.workspace.entity.WorkspaceType;
import com.researchassistant.workspace.repository.WorkspaceMembershipRepository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.hasKey;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.security.jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "app.security.credentials.encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="
})
@AutoConfigureMockMvc
@Transactional
class ResearchProjectControllerIntegrationTests {
    @Autowired private org.springframework.jdbc.core.JdbcTemplate subscriptionFixtureJdbc;
    @Autowired private jakarta.persistence.EntityManager subscriptionFixtureEntityManager;

    private static final String PASSWORD = "correct-password-123";

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper =
            new ObjectMapper().findAndRegisterModules();

    @Autowired
    private UserService userService;

    @Autowired
    private ResearchProjectRepository projectRepository;

    @Autowired
    private ProjectMembershipRepository projectMembershipRepository;

    @Autowired
    private WorkspaceMembershipRepository workspaceMembershipRepository;

    @Autowired
    private ResearchReportTemplateRepository reportTemplateRepository;

    @Test
    void ownerAndAdminCanCreateProjectAndCreatorBecomesLead()
            throws Exception {

        UserResponse owner = createUser();
        UserResponse admin = createUser();
        String ownerToken = login(owner.email()).accessToken();
        String adminToken = login(admin.email()).accessToken();
        WorkspaceResponse workspace = createWorkspace(ownerToken);
        addWorkspaceMember(ownerToken, workspace.id(), admin.email(), "ADMIN")
                .andExpect(status().isCreated());

        ResearchProjectResponse ownerProject = createProject(
                ownerToken,
                workspace.id(),
                "Owner Project"
        );
        ResearchProjectResponse adminProject = createProject(
                adminToken,
                workspace.id(),
                "Admin Project"
        );

        assertProjectCreatorLead(ownerProject.id(), owner.id());
        assertProjectCreatorLead(adminProject.id(), admin.id());
        assertThat(ownerProject.status()).isEqualTo(ResearchProjectStatus.ACTIVE);
        assertThat(adminProject.status()).isEqualTo(ResearchProjectStatus.ACTIVE);
        assertThat(projectRepository.findById(ownerProject.id()).orElseThrow()
                .getNextDocumentNumber()).isEqualTo(1L);
    }

    @Test
    void workspaceMemberCannotCreateProjectAndApiCannotOverrideCounter()
            throws Exception {

        UserResponse owner = createUser();
        UserResponse member = createUser();
        String ownerToken = login(owner.email()).accessToken();
        String memberToken = login(member.email()).accessToken();
        WorkspaceResponse workspace = createWorkspace(ownerToken);
        addWorkspaceMember(ownerToken, workspace.id(), member.email(), "MEMBER")
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/workspaces/{workspaceId}/projects",
                        workspace.id())
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "workspaceId", workspace.id(),
                                "title", "Blocked"
                        ))))
                .andExpect(status().isForbidden());

        String responseJson = mockMvc.perform(post(
                        "/api/v1/workspaces/{workspaceId}/projects",
                        workspace.id()
                )
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "workspaceId": "%s",
                                  "title": "Counter Project",
                                  "nextDocumentNumber": 999
                                }
                                """.formatted(workspace.id())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$", not(hasKey("nextDocumentNumber"))))
                .andReturn()
                .getResponse()
                .getContentAsString();

        ResearchProjectResponse project = objectMapper.readValue(
                responseJson,
                ResearchProjectResponse.class
        );

        assertThat(projectRepository.findById(project.id()).orElseThrow()
                .getNextDocumentNumber()).isEqualTo(1L);
    }

    @Test
    void projectListingRespectsWorkspaceAndProjectMembership()
            throws Exception {

        UserResponse owner = createUser();
        UserResponse admin = createUser();
        UserResponse member = createUser();
        UserResponse noProjectMember = createUser();
        String ownerToken = login(owner.email()).accessToken();
        String adminToken = login(admin.email()).accessToken();
        String memberToken = login(member.email()).accessToken();
        String noProjectToken = login(noProjectMember.email()).accessToken();
        WorkspaceResponse workspace = createWorkspace(ownerToken);
        addWorkspaceMember(ownerToken, workspace.id(), admin.email(), "ADMIN")
                .andExpect(status().isCreated());
        addWorkspaceMember(ownerToken, workspace.id(), member.email(), "MEMBER")
                .andExpect(status().isCreated());
        addWorkspaceMember(ownerToken, workspace.id(), noProjectMember.email(), "MEMBER")
                .andExpect(status().isCreated());

        ResearchProjectResponse visible = createProject(
                ownerToken,
                workspace.id(),
                "Visible"
        );
        createProject(ownerToken, workspace.id(), "Other");
        addProjectMember(ownerToken, visible.id(), member.email(), "VIEWER")
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/workspaces/{workspaceId}/projects",
                        workspace.id())
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2));

        mockMvc.perform(get("/api/v1/workspaces/{workspaceId}/projects",
                        workspace.id())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2));

        mockMvc.perform(get("/api/v1/workspaces/{workspaceId}/projects",
                        workspace.id())
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id")
                        .value(visible.id().toString()));

        mockMvc.perform(get("/api/v1/workspaces/{workspaceId}/projects",
                        workspace.id())
                        .header("Authorization", "Bearer " + noProjectToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0));

        setWorkspaceMembershipStatus(
                workspace.id(),
                member.id(),
                WorkspaceMembershipStatus.REMOVED
        );

        mockMvc.perform(get("/api/v1/workspaces/{workspaceId}/projects",
                        workspace.id())
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void projectDetailRequiresProjectAccessAndActiveWorkspaceMembership()
            throws Exception {

        UserResponse owner = createUser();
        UserResponse editor = createUser();
        UserResponse viewer = createUser();
        UserResponse unrelated = createUser();
        String ownerToken = login(owner.email()).accessToken();
        String editorToken = login(editor.email()).accessToken();
        String viewerToken = login(viewer.email()).accessToken();
        String unrelatedToken = login(unrelated.email()).accessToken();
        WorkspaceResponse workspace = createWorkspace(ownerToken);
        addWorkspaceMember(ownerToken, workspace.id(), editor.email(), "MEMBER")
                .andExpect(status().isCreated());
        addWorkspaceMember(ownerToken, workspace.id(), viewer.email(), "MEMBER")
                .andExpect(status().isCreated());

        ResearchProjectResponse project =
                createProject(ownerToken, workspace.id(), "Detail");
        addProjectMember(ownerToken, project.id(), editor.email(), "EDITOR")
                .andExpect(status().isCreated());
        addProjectMember(ownerToken, project.id(), viewer.email(), "VIEWER")
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/projects/{projectId}", project.id())
                        .header("Authorization", "Bearer " + editorToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/projects/{projectId}", project.id())
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/projects/{projectId}", project.id())
                        .header("Authorization", "Bearer " + unrelatedToken))
                .andExpect(status().isNotFound());

        setWorkspaceMembershipStatus(
                workspace.id(),
                viewer.id(),
                WorkspaceMembershipStatus.SUSPENDED
        );

        mockMvc.perform(get("/api/v1/projects/{projectId}", project.id())
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void ownerAdminAndLeadCanUpdateButViewerCannot()
            throws Exception {

        UserResponse owner = createUser();
        UserResponse admin = createUser();
        UserResponse lead = createUser();
        UserResponse viewer = createUser();
        String ownerToken = login(owner.email()).accessToken();
        String adminToken = login(admin.email()).accessToken();
        String leadToken = login(lead.email()).accessToken();
        String viewerToken = login(viewer.email()).accessToken();
        WorkspaceResponse workspace = createWorkspace(ownerToken);
        addWorkspaceMember(ownerToken, workspace.id(), admin.email(), "ADMIN")
                .andExpect(status().isCreated());
        addWorkspaceMember(ownerToken, workspace.id(), lead.email(), "MEMBER")
                .andExpect(status().isCreated());
        addWorkspaceMember(ownerToken, workspace.id(), viewer.email(), "MEMBER")
                .andExpect(status().isCreated());
        ResearchProjectResponse project =
                createProject(ownerToken, workspace.id(), "Update");
        addProjectMember(ownerToken, project.id(), lead.email(), "LEAD")
                .andExpect(status().isCreated());
        addProjectMember(ownerToken, project.id(), viewer.email(), "VIEWER")
                .andExpect(status().isCreated());

        updateProject(ownerToken, project.id(), "Owner Update")
                .andExpect(status().isOk());
        updateProject(adminToken, project.id(), "Admin Update")
                .andExpect(status().isOk());
        updateProject(leadToken, project.id(), "Lead Update")
                .andExpect(status().isOk());
        updateProject(viewerToken, project.id(), "Viewer Update")
                .andExpect(status().isForbidden());

        ResearchProject stored = projectRepository.findById(project.id())
                .orElseThrow();
        assertThat(stored.getNextDocumentNumber()).isEqualTo(1L);
    }

    @Test
    void statusTransitionsDoNotResetDocumentCounter()
            throws Exception {

        UserResponse owner = createUser();
        String ownerToken = login(owner.email()).accessToken();
        WorkspaceResponse workspace = createWorkspace(ownerToken);
        ResearchProjectResponse project =
                createProject(ownerToken, workspace.id(), "Lifecycle");

        assertThat(project.status()).isEqualTo(ResearchProjectStatus.ACTIVE);
        mockMvc.perform(post("/api/v1/projects/{projectId}/complete",
                        project.id())
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
        mockMvc.perform(post("/api/v1/projects/{projectId}/archive",
                        project.id())
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));
        mockMvc.perform(post("/api/v1/projects/{projectId}/activate",
                        project.id())
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/projects/{projectId}/restore",
                        project.id())
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        ResearchProject stored = projectRepository.findById(project.id())
                .orElseThrow();
        assertThat(stored.getNextDocumentNumber()).isEqualTo(1L);
        assertThat(stored.getStatus()).isEqualTo(ResearchProjectStatus.ACTIVE);
    }

    @Test
    void projectMembershipRulesAreEnforced()
            throws Exception {

        UserResponse owner = createUser();
        UserResponse lead = createUser();
        UserResponse editor = createUser();
        UserResponse viewer = createUser();
        UserResponse outsideWorkspace = createUser();
        String ownerToken = login(owner.email()).accessToken();
        String leadToken = login(lead.email()).accessToken();
        String viewerToken = login(viewer.email()).accessToken();
        WorkspaceResponse workspace = createWorkspace(ownerToken);
        addWorkspaceMember(ownerToken, workspace.id(), lead.email(), "MEMBER")
                .andExpect(status().isCreated());
        addWorkspaceMember(ownerToken, workspace.id(), editor.email(), "MEMBER")
                .andExpect(status().isCreated());
        addWorkspaceMember(ownerToken, workspace.id(), viewer.email(), "MEMBER")
                .andExpect(status().isCreated());
        ResearchProjectResponse project =
                createProject(ownerToken, workspace.id(), "Membership");
        addProjectMember(ownerToken, project.id(), lead.email(), "LEAD")
                .andExpect(status().isCreated());

        addProjectMember(leadToken, project.id(), editor.email(), "EDITOR")
                .andExpect(status().isCreated());
        addProjectMember(leadToken, project.id(), viewer.email(), "VIEWER")
                .andExpect(status().isCreated());
        addProjectMember(leadToken, project.id(), outsideWorkspace.email(), "VIEWER")
                .andExpect(status().isConflict());
        addProjectMember(leadToken, project.id(), editor.email(), "EDITOR")
                .andExpect(status().isConflict());
        addProjectMember(leadToken, project.id(), viewer.email(), "LEAD")
                .andExpect(status().isConflict());
        addProjectMember(viewerToken, project.id(), outsideWorkspace.email(), "VIEWER")
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/projects/{projectId}/members",
                        project.id())
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isOk());
    }

    @Test
    void removalRevokesProjectAccessButKeepsWorkspaceMembership()
            throws Exception {

        UserResponse owner = createUser();
        UserResponse viewer = createUser();
        String ownerToken = login(owner.email()).accessToken();
        String viewerToken = login(viewer.email()).accessToken();
        WorkspaceResponse workspace = createWorkspace(ownerToken);
        addWorkspaceMember(ownerToken, workspace.id(), viewer.email(), "MEMBER")
                .andExpect(status().isCreated());
        ResearchProjectResponse project =
                createProject(ownerToken, workspace.id(), "Removal");
        addProjectMember(ownerToken, project.id(), viewer.email(), "VIEWER")
                .andExpect(status().isCreated());

        removeProjectMember(ownerToken, project.id(), viewer.id())
                .andExpect(status().isNoContent());

        ProjectMembership membership =
                projectMembershipRepository.findByProjectIdAndUserId(
                        project.id(),
                        viewer.id()
                ).orElseThrow();
        assertThat(membership.getStatus())
                .isEqualTo(ProjectMembershipStatus.REMOVED);

        WorkspaceMembership workspaceMembership =
                workspaceMembershipRepository.findByWorkspaceIdAndUserId(
                        workspace.id(),
                        viewer.id()
                ).orElseThrow();
        assertThat(workspaceMembership.getStatus())
                .isEqualTo(WorkspaceMembershipStatus.ACTIVE);

        mockMvc.perform(get("/api/v1/projects/{projectId}", project.id())
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void finalLeadCannotBeRemovedOrDemoted()
            throws Exception {

        UserResponse owner = createUser();
        UserResponse lead = createUser();
        String ownerToken = login(owner.email()).accessToken();
        String leadToken = login(lead.email()).accessToken();
        WorkspaceResponse workspace = createWorkspace(ownerToken);
        addWorkspaceMember(ownerToken, workspace.id(), lead.email(), "MEMBER")
                .andExpect(status().isCreated());
        ResearchProjectResponse project =
                createProject(ownerToken, workspace.id(), "Lead Invariant");
        addProjectMember(ownerToken, project.id(), lead.email(), "LEAD")
                .andExpect(status().isCreated());
        removeProjectMember(ownerToken, project.id(), owner.id())
                .andExpect(status().isNoContent());

        changeProjectRole(ownerToken, project.id(), lead.id(), "VIEWER")
                .andExpect(status().isConflict());
        removeProjectMember(leadToken, project.id(), lead.id())
                .andExpect(status().isConflict());

        long activeLeads =
                projectMembershipRepository.countByProjectIdAndRoleAndStatus(
                        project.id(),
                        ProjectRole.LEAD,
                        ProjectMembershipStatus.ACTIVE
                );

        assertThat(activeLeads).isEqualTo(1L);
    }

    private void assertProjectCreatorLead(UUID projectId, UUID creatorId) {
        ProjectMembership membership =
                projectMembershipRepository.findByProjectIdAndUserId(
                        projectId,
                        creatorId
                ).orElseThrow();
        assertThat(membership.getRole()).isEqualTo(ProjectRole.LEAD);
        assertThat(membership.getStatus())
                .isEqualTo(ProjectMembershipStatus.ACTIVE);
    }

    private UserResponse createUser() {
        String email = "project-test-" + UUID.randomUUID() + "@example.com";
        return userService.createUser(new CreateUserRequest(
                email,
                PASSWORD,
                "Project",
                "Test",
                "en"
        ));
    }

    private AuthTokenResponse login(String email) throws Exception {
        String responseJson = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", PASSWORD
                        ))))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return objectMapper.readValue(responseJson, AuthTokenResponse.class);
    }

    private WorkspaceResponse createWorkspace(String accessToken)
            throws Exception {
        String responseJson = mockMvc.perform(post("/api/v1/workspaces")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Workspace " + UUID.randomUUID(),
                                "type", WorkspaceType.ORGANIZATION.name()
                        ))))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        WorkspaceResponse fixture = objectMapper.readValue(responseJson, WorkspaceResponse.class);
        subscriptionFixtureEntityManager.flush();
        com.researchassistant.subscription.SubscriptionTestAccess.grantResearcher(subscriptionFixtureJdbc, fixture.id());
        return fixture;
    }

    private ResearchProjectResponse createProject(
            String accessToken,
            UUID workspaceId,
            String title
    ) throws Exception {
        String responseJson = mockMvc.perform(post(
                        "/api/v1/workspaces/{workspaceId}/projects",
                        workspaceId
                )
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "workspaceId", workspaceId,
                                "title", title,
                                "description", "Description"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        return objectMapper.readValue(
                responseJson,
                ResearchProjectResponse.class
        );
    }

    private ResearchProjectResponse createProjectWithJson(
            String accessToken,
            UUID workspaceId,
            String json
    ) throws Exception {
        String responseJson = mockMvc.perform(post(
                        "/api/v1/workspaces/{workspaceId}/projects",
                        workspaceId
                )
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        return objectMapper.readValue(
                responseJson,
                ResearchProjectResponse.class
        );
    }

    private ResultActions addWorkspaceMember(
            String accessToken,
            UUID workspaceId,
            String email,
            String role
    ) throws Exception {
        return mockMvc.perform(post(
                        "/api/v1/workspaces/{workspaceId}/members",
                        workspaceId
                )
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "role", role
                        ))));
    }

    private ResultActions addProjectMember(
            String accessToken,
            UUID projectId,
            String email,
            String role
    ) throws Exception {
        return mockMvc.perform(post("/api/v1/projects/{projectId}/members",
                        projectId)
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "role", role
                        ))));
    }

    private ResultActions updateProject(
            String accessToken,
            UUID projectId,
            String title
    ) throws Exception {
        return mockMvc.perform(patch("/api/v1/projects/{projectId}", projectId)
                .header("Authorization", "Bearer " + accessToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {
                          "title": "%s",
                          "nextDocumentNumber": 50
                        }
                        """.formatted(title)));
    }

    private ResultActions changeProjectRole(
            String accessToken,
            UUID projectId,
            UUID userId,
            String role
    ) throws Exception {
        return mockMvc.perform(patch(
                        "/api/v1/projects/{projectId}/members/{userId}/role",
                        projectId,
                        userId
                )
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "role", role
                        ))));
    }

    private ResultActions removeProjectMember(
            String accessToken,
            UUID projectId,
            UUID userId
    ) throws Exception {
        return mockMvc.perform(delete(
                        "/api/v1/projects/{projectId}/members/{userId}",
                        projectId,
                        userId
                )
                        .header("Authorization", "Bearer " + accessToken));
    }

    @Test
    void createProject_withoutWorkspaceIdInBody_succeedsAndDefaultsToPathWorkspace()
            throws Exception {
        UserResponse owner = createUser();
        String ownerToken = login(owner.email()).accessToken();
        WorkspaceResponse workspace = createWorkspace(ownerToken);

        String title = "Path Only Project " + UUID.randomUUID();
        String responseJson = mockMvc.perform(post(
                        "/api/v1/workspaces/{workspaceId}/projects",
                        workspace.id()
                )
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "%s",
                                  "description": "Created with path workspace only"
                                }
                                """.formatted(title)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value(title))
                .andExpect(jsonPath("$.workspaceId").value(workspace.id().toString()))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.currentUserRole").value("LEAD"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        ResearchProjectResponse project = objectMapper.readValue(
                responseJson,
                ResearchProjectResponse.class
        );

        ResearchProject entity = projectRepository.findById(project.id()).orElseThrow();
        assertThat(entity.getNextDocumentNumber()).isEqualTo(1L);
        assertThat(entity.getStatus()).isEqualTo(ResearchProjectStatus.ACTIVE);
        assertThat(entity.getCreatedBy().getId()).isEqualTo(owner.id());

        // Test GET /api/v1/projects/mine
        mockMvc.perform(get("/api/v1/projects/mine")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(project.id().toString()))
                .andExpect(jsonPath("$.content[0].title").value(title));

        // Test filtered GET /api/v1/workspaces/{workspaceId}/projects with q and status
        mockMvc.perform(get("/api/v1/workspaces/{workspaceId}/projects", workspace.id())
                        .header("Authorization", "Bearer " + ownerToken)
                        .param("q", "Path Only")
                        .param("status", "ACTIVE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(project.id().toString()));

        // Filter that does not match
        mockMvc.perform(get("/api/v1/workspaces/{workspaceId}/projects", workspace.id())
                        .header("Authorization", "Bearer " + ownerToken)
                        .param("q", "NonExistentTerm"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void createsAcademicResearchWorkspaceWithResearchReportDefaults()
            throws Exception {
        UserResponse owner = createUser();
        String ownerToken = login(owner.email()).accessToken();
        WorkspaceResponse workspace = createWorkspace(ownerToken);

        ResearchProjectResponse project = createProjectWithJson(
                ownerToken,
                workspace.id(),
                """
                        {
                          "title": "Digital Agriculture Adoption Among Smallholder Farmers",
                          "description": "Formal academic study",
                          "workspaceType": "ACADEMIC_RESEARCH",
                          "studyArea": "Digital Agriculture",
                          "researchType": "GENERAL_ACADEMIC_RESEARCH",
                          "researchAim": "Assess adoption factors among smallholder farmers",
                          "citationStyle": "APA_7"
                        }
                        """
        );

        assertThat(project.workspaceType()).isEqualTo(AcademicWorkspaceType.ACADEMIC_RESEARCH);
        assertThat(project.finalDocumentLabel()).isEqualTo("Research Report");
        assertThat(project.workAreaLabel()).isEqualTo("Study Design");
        ResearchProject stored = projectRepository.findById(project.id()).orElseThrow();
        assertThat(stored.getWorkspaceType()).isEqualTo(AcademicWorkspaceType.ACADEMIC_RESEARCH);
        assertThat(stored.getStudyArea()).isEqualTo("Digital Agriculture");
        assertThat(stored.getStatus()).isEqualTo(ResearchProjectStatus.ACTIVE);
    }

    @Test
    void createsAcademicProjectWorkspaceWithProjectTypeAndProjectReportLabel()
            throws Exception {
        UserResponse owner = createUser();
        String ownerToken = login(owner.email()).accessToken();
        WorkspaceResponse workspace = createWorkspace(ownerToken);

        ResearchProjectResponse project = createProjectWithJson(
                ownerToken,
                workspace.id(),
                """
                        {
                          "title": "Farmer-to-Buyer Agricultural Marketplace",
                          "description": "Capstone implementation project",
                          "workspaceType": "ACADEMIC_PROJECT",
                          "projectType": "SOFTWARE_SYSTEM_DEVELOPMENT",
                          "institution": "Generic University",
                          "department": "Computer Science",
                          "programme": "BSc Software Engineering",
                          "academicYear": "2026/2027",
                          "supervisor": "Dr. Supervisor",
                          "citationStyle": "APA_7"
                        }
                        """
        );

        assertThat(project.workspaceType()).isEqualTo(AcademicWorkspaceType.ACADEMIC_PROJECT);
        assertThat(project.projectType()).isEqualTo(AcademicProjectType.SOFTWARE_SYSTEM_DEVELOPMENT);
        assertThat(project.finalDocumentLabel()).isEqualTo("Project Report");
        ResearchProject stored = projectRepository.findById(project.id()).orElseThrow();
        assertThat(stored.getAcademicProjectType()).isEqualTo(AcademicProjectType.SOFTWARE_SYSTEM_DEVELOPMENT);
        assertThat(stored.getResearchAim()).isNull();
        assertThat(stored.getStatus()).isEqualTo(ResearchProjectStatus.ACTIVE);
    }

    @Test
    void createsCourseworkWorkspaceWithoutResearchMethodologyFields()
            throws Exception {
        UserResponse owner = createUser();
        String ownerToken = login(owner.email()).accessToken();
        WorkspaceResponse workspace = createWorkspace(ownerToken);

        ResearchProjectResponse project = createProjectWithJson(
                ownerToken,
                workspace.id(),
                """
                        {
                          "title": "Software Development Methodologies Assignment",
                          "description": "Compare selected delivery methodologies",
                          "workspaceType": "COURSEWORK",
                          "courseName": "Software Engineering",
                          "courseCode": "SENG 401",
                          "lecturer": "Dr. Lecturer",
                          "citationStyle": "APA_7"
                        }
                        """
        );

        assertThat(project.workspaceType()).isEqualTo(AcademicWorkspaceType.COURSEWORK);
        assertThat(project.finalDocumentLabel()).isEqualTo("Coursework Document");
        assertThat(project.courseName()).isEqualTo("Software Engineering");
        ResearchProject stored = projectRepository.findById(project.id()).orElseThrow();
        assertThat(stored.getResearchAim()).isNull();
        assertThat(stored.getResearchType()).isNull();
        assertThat(stored.getAcademicProjectType()).isNull();
        assertThat(stored.getStatus()).isEqualTo(ResearchProjectStatus.ACTIVE);
    }

    @Test
    void workspaceTypeFilteringAndTypeChangeProtectionAreEnforced()
            throws Exception {
        UserResponse owner = createUser();
        String ownerToken = login(owner.email()).accessToken();
        WorkspaceResponse workspace = createWorkspace(ownerToken);

        createProjectWithJson(ownerToken, workspace.id(), """
                {"title":"Research Workspace","workspaceType":"ACADEMIC_RESEARCH"}
                """);
        createProjectWithJson(ownerToken, workspace.id(), """
                {"title":"Project Workspace","workspaceType":"ACADEMIC_PROJECT","projectType":"GENERAL_ACADEMIC_PROJECT"}
                """);
        ResearchProjectResponse coursework = createProjectWithJson(ownerToken, workspace.id(), """
                {"title":"Coursework Workspace","workspaceType":"COURSEWORK","courseName":"Software Engineering"}
                """);

        mockMvc.perform(get("/api/v1/workspaces/{workspaceId}/projects", workspace.id())
                        .header("Authorization", "Bearer " + ownerToken)
                        .param("workspaceType", "COURSEWORK"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(coursework.id().toString()));

        mockMvc.perform(patch("/api/v1/projects/{projectId}", coursework.id())
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "workspaceType": "ACADEMIC_RESEARCH"
                                }
                                """))
                .andExpect(status().isConflict());
    }

    @Test
    void projectTypeIsRejectedOutsideAcademicProjectWorkspaces()
            throws Exception {
        UserResponse owner = createUser();
        String ownerToken = login(owner.email()).accessToken();
        WorkspaceResponse workspace = createWorkspace(ownerToken);

        mockMvc.perform(post("/api/v1/workspaces/{workspaceId}/projects", workspace.id())
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Invalid Coursework",
                                  "workspaceType": "COURSEWORK",
                                  "projectType": "SOFTWARE_SYSTEM_DEVELOPMENT"
                                }
                                """))
                .andExpect(status().isConflict());
    }

    @Test
    void reportTemplateCompatibilityIsEnforced()
            throws Exception {
        UserResponse owner = createUser();
        String ownerToken = login(owner.email()).accessToken();
        WorkspaceResponse workspace = createWorkspace(ownerToken);
        ResearchReportTemplate courseworkTemplate = new ResearchReportTemplate();
        courseworkTemplate.setName("Generic Coursework Compatibility Test");
        courseworkTemplate.setType(ResearchReportType.COURSEWORK);
        courseworkTemplate.setSupportedWorkspaceTypes("COURSEWORK");
        courseworkTemplate.setSystemTemplate(true);
        courseworkTemplate.setConfigurationJson("{\"chapters\":[]}");
        reportTemplateRepository.save(courseworkTemplate);

        mockMvc.perform(post("/api/v1/workspaces/{workspaceId}/projects", workspace.id())
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Template Mismatch",
                                  "workspaceType": "ACADEMIC_RESEARCH",
                                  "reportTemplateId": "%s"
                                }
                                """.formatted(courseworkTemplate.getId())))
                .andExpect(status().isConflict());
    }

    @Test
    void acceptanceTest4_existingPreMigrationProjectOpensSafelyWithoutRecreation()
            throws Exception {
        UserResponse owner = createUser();
        String ownerToken = login(owner.email()).accessToken();
        WorkspaceResponse workspace = createWorkspace(ownerToken);

        // Simulate an existing pre-migration project created with legacy defaults
        ResearchProjectResponse created = createProject(
                ownerToken,
                workspace.id(),
                "Pre-Migration Legacy Research Study"
        );

        ResearchProject legacyProject = projectRepository.findById(created.id()).orElseThrow();
        legacyProject.setNextDocumentNumber(42L);
        legacyProject.setStatus(ResearchProjectStatus.ACTIVE);
        projectRepository.save(legacyProject);

        // Open existing pre-migration project via API
        String responseJson = mockMvc.perform(get("/api/v1/projects/{projectId}", legacyProject.getId())
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(legacyProject.getId().toString()))
                .andExpect(jsonPath("$.title").value("Pre-Migration Legacy Research Study"))
                .andExpect(jsonPath("$.workspaceType").value("ACADEMIC_RESEARCH"))
                .andExpect(jsonPath("$.finalDocumentLabel").value("Research Report"))
                .andExpect(jsonPath("$.workAreaLabel").value("Study Design"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        ResearchProjectResponse response = objectMapper.readValue(responseJson, ResearchProjectResponse.class);
        assertThat(response.id()).isEqualTo(legacyProject.getId());
        assertThat(response.workspaceType()).isEqualTo(AcademicWorkspaceType.ACADEMIC_RESEARCH);
        assertThat(response.finalDocumentLabel()).isEqualTo("Research Report");

        // Verify nextDocumentNumber allocation state is preserved
        ResearchProject refreshed = projectRepository.findById(legacyProject.getId()).orElseThrow();
        assertThat(refreshed.getNextDocumentNumber()).isEqualTo(42L);
        assertThat(refreshed.getId()).isEqualTo(legacyProject.getId());
    }

    @Test
    void marketplaceBriefPersistsAndUpdatesWithoutAffectingProjectType() throws Exception {
        UserResponse owner = createUser();
        String token = login(owner.email()).accessToken();
        WorkspaceResponse workspace = createWorkspace(token);
        String response = mockMvc.perform(post("/api/v1/workspaces/{workspaceId}/projects", workspace.id())
                .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("title", "Farmer-to-Buyer Agricultural Marketplace",
                        "workspaceType", "ACADEMIC_PROJECT", "projectType", "SOFTWARE_SYSTEM_DEVELOPMENT",
                        "projectBrief", Map.of("developmentType", "WEB_APPLICATION", "problemBeingAddressed", "Farmers need reliable buyer access",
                                "targetUsers", "Farmers; Buyers; Administrators", "coreFeatures", "Registration; Mobile Money (planned)", "projectContext", "Ghana")))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.projectBrief.developmentType").value("WEB_APPLICATION"))
                .andReturn().getResponse().getContentAsString();
        var created=objectMapper.readValue(response, ResearchProjectResponse.class);
        mockMvc.perform(get("/api/v1/projects/{id}",created.id()).header("Authorization","Bearer "+token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.projectBrief.projectContext").value("Ghana"));
        mockMvc.perform(patch("/api/v1/projects/{id}/brief",created.id()).header("Authorization","Bearer "+token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"developmentType\":\"WEB_APPLICATION\",\"projectContext\":\"Northern Ghana\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.projectBrief.projectContext").value("Northern Ghana"))
                .andExpect(jsonPath("$.projectType").value("SOFTWARE_SYSTEM_DEVELOPMENT"));
        assertThat(projectRepository.findById(created.id()).orElseThrow().getProjectBrief().getProjectContext()).isEqualTo("Northern Ghana");
        mockMvc.perform(get("/api/v1/projects/{id}/dashboard",created.id()).header("Authorization","Bearer "+token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.project.projectBrief.projectContext").value("Northern Ghana"));
    }

    @Test
    void structuredBriefArraysAndConfirmedDocumentTypeRoundTripThroughHttp() throws Exception {
        UserResponse owner=createUser(); String token=login(owner.email()).accessToken();
        WorkspaceResponse workspace=createWorkspace(token);
        String response=mockMvc.perform(post("/api/v1/workspaces/{workspaceId}/projects",workspace.id())
                .header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"title":"Structured brief HTTP acceptance","workspaceType":"ACADEMIC_PROJECT",
                     "projectType":"SOFTWARE_SYSTEM_DEVELOPMENT","documentType":"PROJECT_PROPOSAL",
                     "projectBrief":{"developmentType":"WEB_APPLICATION","targetUsers":[" Farmer ","Buyer","Farmer",""],
                     "coreFeatures":["Ordering","Payments"],"expectedOutputs":["Web Application","Proposal"],
                     "customDetails":[{"label":"Deployment Context","value":"District offices"}]}}
                    """))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.projectBrief.targetUsers.length()").value(2))
                .andExpect(jsonPath("$.projectBrief.targetUsers[0]").value("Farmer"))
                .andExpect(jsonPath("$.projectBrief.coreFeatures[1]").value("Payments"))
                .andExpect(jsonPath("$.projectBrief.customDetails[0].value").value("District offices"))
                .andReturn().getResponse().getContentAsString();
        var created=objectMapper.readValue(response,ResearchProjectResponse.class);
        mockMvc.perform(post("/api/v1/projects/{id}/reports/ensure",created.id()).header("Authorization","Bearer "+token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.type").value("PROJECT_PROPOSAL"));
        mockMvc.perform(get("/api/v1/projects/{id}",created.id()).header("Authorization","Bearer "+token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.projectBrief.expectedOutputs[1]").value("Proposal"));
        mockMvc.perform(get("/api/v1/projects/{id}/dashboard",created.id()).header("Authorization","Bearer "+token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.project.projectBrief.targetUsers[1]").value("Buyer"))
                .andExpect(jsonPath("$.project.projectBrief.customDetails[0].value").value("District offices"));
    }

    @Autowired org.springframework.jdbc.core.JdbcTemplate purgeJdbc;

    @Test void authenticatedPermanentDeleteRemovesMultipleDevelopmentTypes() throws Exception {
        var owner=createUser();
        String token=login(owner.email()).accessToken(); // normal application authentication
        var workspace=createWorkspace(token);
        var project=createProject(token,workspace.id(),"Disposable multi-type purge HTTP acceptance");
        projectRepository.flush();
        purgeJdbc.update("insert into project_brief_development_types values (?,'WEB_APPLICATION'),(?,'MOBILE_APPLICATION')",project.id(),project.id());
        assertThat(purgeJdbc.queryForObject("select count(*) from project_brief_development_types where project_id=?",Long.class,project.id())).isEqualTo(2L);
        mockMvc.perform(post("/api/v1/projects/{id}/trash",project.id()).header("Authorization","Bearer "+token))
                .andExpect(status().isOk());
        projectRepository.flush(); // this test shares a transaction across requests; real HTTP commits the trash request
        mockMvc.perform(delete("/api/v1/projects/{id}/permanent",project.id()).header("Authorization","Bearer "+token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"confirmation\":\"DELETE\"}"))
                .andExpect(status().isNoContent());
        assertThat(purgeJdbc.queryForObject("select count(*) from project_brief_development_types where project_id=?",Long.class,project.id())).isZero();
        assertThat(projectRepository.existsById(project.id())).isFalse();
    }


    @Test void authenticatedMetadataPreviewAndApplyUsePlainJsonAndKeepReferenceIdentity() throws Exception {
        var owner=createUser();String token=login(owner.email()).accessToken();var workspace=createWorkspace(token);
        var project=createProject(token,workspace.id(),"Disposable metadata HTTP acceptance");
        var response=mockMvc.perform(post("/api/v1/projects/{id}/references",project.id()).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"REPORT\",\"title\":\"Evaluation of community transport access\",\"origin\":\"IMPORTED\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var created=objectMapper.readTree(response);String reference=created.path("projectReferenceId").asText();
        String citation="@techreport{x,title={Evaluation of community transport access},author={Mensah, Ama},year={2024}}";
        var rawPreview=mockMvc.perform(post("/api/v1/references/{id}/metadata/preview",reference).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("source","BIBTEX","content",citation))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        var preview=objectMapper.readTree(rawPreview);var fields=new java.util.ArrayList<String>();
        for(var change:preview.path("changes")){
            fields.add(change.path("field").asText());
            if(change.path("field").asText().equals("authors")){
                assertThat(change.path("proposed").isArray()).isTrue();
                assertThat(change.path("proposed").path(0).path("familyName").asText()).isEqualTo("Mensah");
            }
        }
        mockMvc.perform(post("/api/v1/references/{id}/metadata/apply",reference).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("proposalId",preview.path("proposalId").asText(),"fields",fields,"replaceStrongerMetadata",false,"confirmIdentifierChange",true))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.projectReferenceId").value(reference));
        mockMvc.perform(get("/api/v1/references/{id}",reference).header("Authorization","Bearer "+token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.projectReferenceId").value(reference)).andExpect(jsonPath("$.citationReady").value(true));
        var history=mockMvc.perform(get("/api/v1/references/{id}/metadata/history",reference).header("Authorization","Bearer "+token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        var audit=objectMapper.readTree(history);
        assertThat(audit.path("corrections").size()).isGreaterThan(0);
        for(var field:audit.path("fields"))if(field.path("field_name").asText().equals("title"))assertThat(field.path("current_value").asText()).isEqualTo("Evaluation of community transport access");
    }

    private void setWorkspaceMembershipStatus(
            UUID workspaceId,
            UUID userId,
            WorkspaceMembershipStatus status
    ) {
        WorkspaceMembership membership =
                workspaceMembershipRepository.findByWorkspaceIdAndUserId(
                        workspaceId,
                        userId
                ).orElseThrow();
        membership.setStatus(status);
    }
}
