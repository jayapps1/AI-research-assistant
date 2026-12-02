package com.researchassistant.template.dto;

import com.researchassistant.analysis.entity.ReportChapterType;
import com.researchassistant.analysis.entity.SectionGenerationPolicy;
import com.researchassistant.analysis.entity.SectionRequirementLevel;
import com.researchassistant.analysis.entity.SectionSemanticPurpose;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class AcademicTemplateDtos {

    public static final String NOT_SPECIFIED = "NOT_SPECIFIED";

    /** Provenance of a single formatting rule. */
    public static final String SOURCE_EXTRACTED = "EXTRACTED";
    public static final String SOURCE_USER_OVERRIDE = "USER_OVERRIDE";
    public static final String SOURCE_DEFAULT_FALLBACK = "DEFAULT_FALLBACK";
    public static final String SOURCE_NOT_SPECIFIED = "NOT_SPECIFIED";

    public record ExtractedAcademicTemplate(
            String institution,
            String department,
            String programme,
            String documentType,
            String citationStyle,
            List<TemplateSectionDefinitionDto> frontMatter,
            List<TemplateChapterDefinitionDto> chapters,
            List<TemplateSectionDefinitionDto> appendices,
            TemplateFormattingRulesDto formattingRules,
            List<UncertainItemDto> uncertainItems
    ) {
        public ExtractedAcademicTemplate {
            frontMatter = frontMatter != null ? frontMatter : List.of();
            chapters = chapters != null ? chapters : List.of();
            appendices = appendices != null ? appendices : List.of();
            uncertainItems = uncertainItems != null ? uncertainItems : List.of();
            formattingRules = formattingRules != null ? formattingRules : TemplateFormattingRulesDto.defaultUnspecified();
            institution = institution != null && !institution.isBlank() ? institution : NOT_SPECIFIED;
            department = department != null && !department.isBlank() ? department : NOT_SPECIFIED;
            programme = programme != null && !programme.isBlank() ? programme : NOT_SPECIFIED;
            documentType = documentType != null && !documentType.isBlank() ? documentType : NOT_SPECIFIED;
            citationStyle = citationStyle != null && !citationStyle.isBlank() ? citationStyle : NOT_SPECIFIED;
        }
    }

    /**
     * Formatting rules of an uploaded guideline. {@code NOT_SPECIFIED} is a valid extraction result meaning the
     * guideline did not clearly specify the rule; it never means the rule is read-only.
     *
     * <p>{@code ruleSources} records the provenance of each rule field (EXTRACTED, USER_OVERRIDE,
     * DEFAULT_FALLBACK, NOT_SPECIFIED). Keys: fontFamily, bodyFontSize, heading1FontSize, heading2FontSize,
     * lineSpacing, marginTop, marginBottom, marginLeft, marginRight, pageNumbering, chapterBreak.
     */
    public record TemplateFormattingRulesDto(
            String fontFamily,
            String bodyFontSize,
            String heading1FontSize,
            String heading2FontSize,
            String lineSpacing,
            TemplateMarginsDto margins,
            String numberingStyle,
            String pageNumbering,
            String chapterBreak,
            Map<String, String> ruleSources
    ) {
        public TemplateFormattingRulesDto {
            ruleSources = ruleSources != null
                    ? Collections.unmodifiableMap(new LinkedHashMap<>(ruleSources))
                    : Map.of();
            margins = margins != null ? margins : TemplateMarginsDto.defaultUnspecified();
        }

        public TemplateFormattingRulesDto(
                String fontFamily,
                String bodyFontSize,
                String heading1FontSize,
                String heading2FontSize,
                String lineSpacing,
                TemplateMarginsDto margins,
                String numberingStyle,
                String pageNumbering,
                String chapterBreak
        ) {
            this(fontFamily, bodyFontSize, heading1FontSize, heading2FontSize, lineSpacing, margins,
                    numberingStyle, pageNumbering, chapterBreak, Map.of());
        }

        public static TemplateFormattingRulesDto defaultUnspecified() {
            return new TemplateFormattingRulesDto(
                    NOT_SPECIFIED, NOT_SPECIFIED, NOT_SPECIFIED, NOT_SPECIFIED,
                    NOT_SPECIFIED, TemplateMarginsDto.defaultUnspecified(),
                    NOT_SPECIFIED, NOT_SPECIFIED, NOT_SPECIFIED
            );
        }

        public TemplateFormattingRulesDto withRuleSources(Map<String, String> sources) {
            return new TemplateFormattingRulesDto(fontFamily, bodyFontSize, heading1FontSize, heading2FontSize,
                    lineSpacing, margins, numberingStyle, pageNumbering, chapterBreak, sources);
        }
    }

    public record TemplateMarginsDto(
            String leftMargin,
            String rightMargin,
            String topMargin,
            String bottomMargin
    ) {
        public static TemplateMarginsDto defaultUnspecified() {
            return new TemplateMarginsDto(NOT_SPECIFIED, NOT_SPECIFIED, NOT_SPECIFIED, NOT_SPECIFIED);
        }
    }

    public record TemplateChapterDefinitionDto(
            Integer chapterNumber,
            String title,
            ReportChapterType type,
            boolean required,
            List<TemplateSectionDefinitionDto> sections
    ) {
        public TemplateChapterDefinitionDto {
            sections = sections != null ? sections : List.of();
            type = type != null ? type : ReportChapterType.CUSTOM;
        }
    }

    public record TemplateSectionDefinitionDto(
            String sectionNumber,
            String heading,
            SectionRequirementLevel requirementLevel,
            SectionSemanticPurpose semanticPurpose,
            SectionGenerationPolicy generationPolicy,
            String description,
            List<TemplateSectionDefinitionDto> subsections
    ) {
        public TemplateSectionDefinitionDto {
            subsections = subsections != null ? subsections : List.of();
            requirementLevel = requirementLevel != null ? requirementLevel : SectionRequirementLevel.REQUIRED;
            semanticPurpose = semanticPurpose != null ? semanticPurpose : SectionSemanticPurpose.CUSTOM;
            generationPolicy = generationPolicy != null ? generationPolicy : semanticPurpose.defaultPolicy();
        }
    }

    /**
     * An item the extractor was not sure about. {@code resolved} becomes true once the reviewer has manually
     * supplied or confirmed the value.
     */
    public record UncertainItemDto(
            String itemType,
            String rawText,
            String reason,
            double confidence,
            boolean resolved
    ) {
        public UncertainItemDto(String itemType, String rawText, String reason, double confidence) {
            this(itemType, rawText, reason, confidence, false);
        }
    }

    /**
     * PROJECT metadata: belongs to the user's project/workspace, never to the uploaded template. Template-detected
     * metadata lives on {@link ExtractedAcademicTemplate} and is only a suggestion.
     */
    public record ProjectMetadataDto(
            String institution,
            String department,
            String programme,
            String academicYear,
            String supervisor
    ) {}

    public record AcademicDocumentGuidelineResponse(
            UUID id,
            UUID workspaceId,
            UUID projectId,
            UUID documentId,
            String originalFileName,
            String sourceType,
            int version,
            String status,
            String institution,
            String department,
            String programme,
            String documentType,
            String citationStyle,
            ExtractedAcademicTemplate extractedTemplate,
            String uploadedAt,
            String approvedAt,
            String approvedBy,
            ProjectMetadataDto projectMetadata
    ) {
        public AcademicDocumentGuidelineResponse(
                UUID id, UUID workspaceId, UUID projectId, UUID documentId, String originalFileName,
                String sourceType, int version, String status, String institution, String department,
                String programme, String documentType, String citationStyle,
                ExtractedAcademicTemplate extractedTemplate, String uploadedAt, String approvedAt, String approvedBy
        ) {
            this(id, workspaceId, projectId, documentId, originalFileName, sourceType, version, status,
                    institution, department, programme, documentType, citationStyle, extractedTemplate,
                    uploadedAt, approvedAt, approvedBy, null);
        }
    }

    public record UpdateAcademicGuidelineRequest(
            String institution,
            String department,
            String programme,
            String documentType,
            String citationStyle,
            ExtractedAcademicTemplate templateStructure,
            ProjectMetadataDto projectMetadata
    ) {
        public UpdateAcademicGuidelineRequest(
                String institution, String department, String programme, String documentType,
                String citationStyle, ExtractedAcademicTemplate templateStructure
        ) {
            this(institution, department, programme, documentType, citationStyle, templateStructure, null);
        }
    }

    public record ApproveGuidelineRequest(
            UUID targetProjectId,
            boolean applyToProject,
            boolean preserveExistingContent
    ) {}

    public record DocumentStructureValidationResponse(
            boolean valid,
            List<ValidationWarning> warnings,
            int totalSections,
            int requiredSections,
            int presentRequiredSections,
            int missingRequiredSections
    ) {}

    public record ValidationWarning(
            String code,
            String message,
            String sectionHeading,
            String chapterTitle,
            SectionRequirementLevel level
    ) {}

    public record DynamicTableOfContentsResponse(
            UUID reportId,
            String reportTitle,
            List<TocChapterItem> chapters,
            int totalChapters,
            int totalSections
    ) {}

    public record TocChapterItem(
            UUID id,
            Integer chapterNumber,
            String title,
            ReportChapterType type,
            int displayOrder,
            int estimatedPageNumber,
            List<TocSectionItem> sections
    ) {}

    public record TocSectionItem(
            UUID id,
            UUID parentSectionId,
            String sectionNumber,
            String heading,
            int level,
            int displayOrder,
            int estimatedPageNumber,
            SectionRequirementLevel requirementLevel,
            SectionSemanticPurpose semanticPurpose,
            List<TocSectionItem> subsections
    ) {}

    public record RecommendedTemplateResponse(
            UUID id,
            String name,
            String type,
            String institution,
            String department,
            String supportedWorkspaceTypes,
            String description,
            boolean systemTemplate,
            int relevanceScore,
            String relevanceReason
    ) {}
}
