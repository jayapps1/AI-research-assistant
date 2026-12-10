package com.researchassistant.workspace.entity;

import com.researchassistant.identity.entity.User;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(
        name = "workspace_creation_drafts",
        uniqueConstraints = @UniqueConstraint(name = "uk_workspace_creation_drafts_user", columnNames = {"user_id"})
)
@Getter
@Setter
@NoArgsConstructor
public class WorkspaceDraft {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(name = "workspace_type", length = 60)
    private String workspaceType;

    @Column(name = "title", length = 255)
    private String title;

    @Column(name = "project_type", length = 60)
    private String projectType;

    @Column(name = "document_type", length = 60)
    private String documentType;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "problem", columnDefinition = "TEXT")
    private String problem;

    @Column(name = "proposed_solution", columnDefinition = "TEXT")
    private String proposedSolution;

    @Column(name = "location", length = 255)
    private String location;

    @Column(name = "institution", length = 255)
    private String institution;

    @Column(name = "department", length = 255)
    private String department;

    @Column(name = "programme", length = 255)
    private String programme;

    @Column(name = "citation_style", length = 60)
    private String citationStyle;

    @Column(name = "current_step")
    private int currentStep = 1;

    @Column(name = "draft_data_json", columnDefinition = "TEXT")
    private String draftDataJson;

    @Column(name = "uploaded_guideline_file_id")
    private UUID uploadedGuidelineFileId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @PrePersist
    void onCreate() {
        if (id == null) id = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();
        if (createdAt == null) createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = OffsetDateTime.now();
    }
}
