package com.researchassistant.workspace.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record WorkspaceDraftDto(
        UUID id,
        String workspaceType,
        String title,
        String projectType,
        String documentType,
        String description,
        String problem,
        String proposedSolution,
        String location,
        String institution,
        String department,
        String programme,
        String citationStyle,
        int currentStep,
        String draftDataJson,
        UUID uploadedGuidelineFileId,
        OffsetDateTime updatedAt
) {
    public static WorkspaceDraftDto from(com.researchassistant.workspace.entity.WorkspaceDraft entity) {
        if (entity == null) return null;
        return new WorkspaceDraftDto(
                entity.getId(),
                entity.getWorkspaceType(),
                entity.getTitle(),
                entity.getProjectType(),
                entity.getDocumentType(),
                entity.getDescription(),
                entity.getProblem(),
                entity.getProposedSolution(),
                entity.getLocation(),
                entity.getInstitution(),
                entity.getDepartment(),
                entity.getProgramme(),
                entity.getCitationStyle(),
                entity.getCurrentStep(),
                entity.getDraftDataJson(),
                entity.getUploadedGuidelineFileId(),
                entity.getUpdatedAt()
        );
    }
}
