package com.researchassistant.template.dto;

import com.researchassistant.analysis.entity.*;
import com.researchassistant.project.entity.*;
import java.util.*;

/** Versioned, typed metadata on the existing report template; empty lists mean unknown, not universal support. */
public final class TemplateIntelligence {
    private TemplateIntelligence() {}
    public record Profile(int schemaVersion, List<AcademicWorkspaceType> supportedWorkspaceTypes,
        List<AcademicProjectType> supportedProjectTypes, List<String> supportedResearchTypes,
        List<String> supportedMethodologies, List<String> supportedInstitutions,
        List<String> supportedDepartments, List<String> supportedProgrammes,
        ResearchReportType documentType, List<String> supportedStages, List<Module> projectWorkModules,
        List<Section> sections, List<String> academicValidationRules, List<String> aiGenerationPolicies) {}
    public record Module(String key, String label, boolean required, List<SectionSemanticPurpose> sectionPurposes,
        List<String> expectedEvidenceTypes, List<String> expectedAnalysisCapabilities) {}
    public record Section(String key, String chapterTitle, String heading, SectionSemanticPurpose semanticPurpose,
        boolean required, int displayOrder, List<String> evidenceExpectations, List<String> analysisExpectations,
        SectionGenerationPolicy generationPolicy, List<String> validationPolicy) {}
    public record Recommendation(UUID templateId, String templateName, int compatibilityScore, boolean recommended,
        List<String> matchingReasons, List<String> warnings, List<String> missingCompatibilityInformation,
        List<AcademicWorkspaceType> supportedWorkspaceType, List<AcademicProjectType> supportedProjectType,
        ResearchReportType finalDocumentType) {}
    public record Selection(UUID templateId) {}
    public record Impact(UUID templateId, String currentTemplate, String newTemplate, List<String> newRequiredAreas,
        List<String> existingContentPreserved, List<String> potentialConflicts, String preservationMessage) {}
    public record Workflow(UUID projectId, AcademicWorkspaceType workspaceType, AcademicProjectType projectType,
        UUID templateId, String templateName, String projectStage, String researchDesign,
        List<Module> modules, List<Section> sectionRequirements, List<String> warnings) {}
}
