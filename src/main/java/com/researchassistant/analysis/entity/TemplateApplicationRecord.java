package com.researchassistant.analysis.entity;

import com.researchassistant.identity.entity.User;
import com.researchassistant.project.entity.ResearchProject;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "template_application_records")
@Getter
@Setter
@NoArgsConstructor
public class TemplateApplicationRecord {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private ResearchProject project;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "report_id")
    private ResearchReport report;

    @Enumerated(EnumType.STRING)
    @Column(name = "previous_template_source", length = 40)
    private TemplateSource previousTemplateSource;

    @Column(name = "previous_template_id")
    private UUID previousTemplateId;

    @Column(name = "previous_guideline_id")
    private UUID previousGuidelineId;

    @Enumerated(EnumType.STRING)
    @Column(name = "new_template_source", nullable = false, length = 40)
    private TemplateSource newTemplateSource;

    @Column(name = "new_template_id")
    private UUID newTemplateId;

    @Column(name = "new_guideline_id")
    private UUID newGuidelineId;

    @Column(name = "new_template_name", length = 255)
    private String newTemplateName;

    @Column(name = "new_template_version", nullable = false)
    private int newTemplateVersion = 1;

    @Column(name = "mapped_sections_count", nullable = false)
    private int mappedSectionsCount;

    @Column(name = "recovered_sections_count", nullable = false)
    private int recoveredSectionsCount;

    @Column(name = "chapters_created_count", nullable = false)
    private int chaptersCreatedCount;

    @Column(name = "sections_created_count", nullable = false)
    private int sectionsCreatedCount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "applied_by")
    private User appliedBy;

    @Column(name = "applied_at", nullable = false, updatable = false)
    private OffsetDateTime appliedAt;

    @PrePersist
    void onCreate() {
        if (id == null) id = UUID.randomUUID();
        if (appliedAt == null) appliedAt = OffsetDateTime.now();
        if (newTemplateVersion < 1) newTemplateVersion = 1;
    }
}
