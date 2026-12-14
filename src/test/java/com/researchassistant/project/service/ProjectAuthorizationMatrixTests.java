package com.researchassistant.project.service;

import com.researchassistant.identity.entity.User;
import com.researchassistant.project.entity.*;
import com.researchassistant.project.repository.*;
import com.researchassistant.workspace.entity.*;
import com.researchassistant.workspace.service.WorkspaceAuthorizationService;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProjectAuthorizationMatrixTests {
    @Test void projectRolesAndWorkspaceAdministratorsEnforceMutationBoundary() {
        for (WorkspaceRole workspaceRole : WorkspaceRole.values()) {
            for (ProjectRole projectRole : ProjectRole.values()) {
                var projects = mock(ResearchProjectRepository.class);
                var memberships = mock(ProjectMembershipRepository.class);
                var workspaceAuth = mock(WorkspaceAuthorizationService.class);
                var project = mock(ResearchProject.class);
                var workspace = mock(Workspace.class);
                var user = mock(User.class);
                var workspaceMember = mock(WorkspaceMembership.class);
                var member = mock(ProjectMembership.class);
                UUID projectId = UUID.randomUUID(), workspaceId = UUID.randomUUID(), userId = UUID.randomUUID();
                when(projects.findById(projectId)).thenReturn(Optional.of(project));
                when(project.getWorkspace()).thenReturn(workspace);
                when(workspace.getId()).thenReturn(workspaceId);
                when(user.getId()).thenReturn(userId);
                when(workspaceAuth.requireActiveMembership(workspaceId,user)).thenReturn(workspaceMember);
                when(workspaceMember.getRole()).thenReturn(workspaceRole);
                when(member.getRole()).thenReturn(projectRole);
                when(memberships.findByProjectIdAndUserIdAndStatus(projectId,userId,ProjectMembershipStatus.ACTIVE)).thenReturn(Optional.of(member));
                var auth = new ProjectAuthorizationService(projects,memberships,workspaceAuth);
                assertDoesNotThrow(() -> auth.requireProjectViewer(projectId,user));
                boolean workspaceAdmin = workspaceRole != WorkspaceRole.MEMBER;
                boolean editor = workspaceAdmin || projectRole == ProjectRole.LEAD || projectRole == ProjectRole.EDITOR;
                boolean admin = workspaceAdmin || projectRole == ProjectRole.LEAD;
                if(editor) assertDoesNotThrow(() -> auth.requireProjectEditor(projectId,user));
                else assertThrows(com.researchassistant.project.exception.ProjectAccessDeniedException.class, () -> auth.requireProjectEditor(projectId,user));
                if(admin) assertDoesNotThrow(() -> auth.requireProjectAdminAccess(projectId,user));
                else assertThrows(com.researchassistant.project.exception.ProjectAccessDeniedException.class, () -> auth.requireProjectAdminAccess(projectId,user));
            }
        }
    }
}
