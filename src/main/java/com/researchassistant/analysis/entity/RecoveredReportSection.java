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
@Table(name = "recovered_report_sections")
@Getter
@Setter
@NoArgsConstructor
public class RecoveredReportSection {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private ResearchProject project;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "report_id", nullable = false)
    private ResearchReport report;

    @Column(name = "source_template_name", length = 255)
    private String sourceTemplateName;

    @Column(name = "applied_guideline_id")
    private UUID appliedGuidelineId;

    @Column(name = "original_chapter_title", length = 255)
    private String originalChapterTitle;

    @Column(name = "original_section_number", length = 32)
    private String originalSectionNumber;

    @Column(name = "original_heading", nullable = false, length = 255)
    private String originalHeading;

    @Enumerated(EnumType.STRING)
    @Column(name = "semantic_purpose", length = 80)
    private SectionSemanticPurpose semanticPurpose;

    @Column(columnDefinition = "TEXT")
    private String content;

    @Column(name = "content_json", columnDefinition = "TEXT")
    private String contentJson;

    @Column(name = "plain_text", columnDefinition = "TEXT")
    private String plainText;

    @Column(nullable = false, length = 30)
    private String status = "RECOVERED";

    @Column(name = "reinserted_section_id")
    private UUID reinsertedSectionId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by")
    private User createdBy;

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
        if (status == null || status.isBlank()) status = "RECOVERED";
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = OffsetDateTime.now();
    }
}
