package com.researchassistant.ai.orchestration;

import com.researchassistant.academic.context.*;
import com.researchassistant.analysis.entity.SectionSemanticPurpose;
import com.researchassistant.analysis.service.AcademicDocumentPolicy;
import com.researchassistant.identity.entity.User;
import org.springframework.stereotype.Component;

/** Shared adapter for academic tasks outside the report-section UI. Authorization is never optional. */
@Component
public class ResearchContextBuilder {
    private final AcademicContextService contexts;
    private final ProjectContextSelector selector;
    public ResearchContextBuilder(AcademicContextService contexts,ProjectContextSelector selector){this.contexts=contexts;this.selector=selector;}
    public AiTaskRequest enrich(AiTaskRequest request,User user) {
        var temporary=com.researchassistant.academic.artifact.GenerationInstructions.parse(request.queryOrInstruction());
        if(!temporary.artifacts().isEmpty())throw new IllegalArgumentException("ARTIFACT_SECTION_REQUIRED: Use the section draft assistant to bind artifact commands to a selected section.");
        if(request.projectId()==null)return request;
        var c=contexts.load(request.projectId(),null,user,false);
        SectionSemanticPurpose purpose=switch(request.taskType()) {
            case RESEARCH_PROBLEM_DRAFT -> SectionSemanticPurpose.PROBLEM_STATEMENT;
            case OBJECTIVE_DRAFT -> SectionSemanticPurpose.OBJECTIVES;
            case RESEARCH_QUESTION_DRAFT -> SectionSemanticPurpose.RESEARCH_QUESTIONS;
            case HYPOTHESIS_DRAFT -> SectionSemanticPurpose.HYPOTHESES;
            case METHODOLOGY_DRAFT -> SectionSemanticPurpose.METHODOLOGY;
            case QUESTIONNAIRE_DRAFT,INTERVIEW_GUIDE_DRAFT,FOCUS_GROUP_GUIDE_DRAFT,OBSERVATION_CHECKLIST_DRAFT -> SectionSemanticPurpose.RESEARCH_INSTRUMENT;
            case DATA_COLLECTION_METHOD_DRAFT -> SectionSemanticPurpose.DATA_COLLECTION_METHOD;
            case LITERATURE_REVIEW_DRAFT,LITERATURE_MATRIX_EXTRACTION -> SectionSemanticPurpose.LITERATURE_REVIEW;
            case FINDING_DRAFT -> SectionSemanticPurpose.FINDINGS;
            case DISCUSSION_DRAFT -> SectionSemanticPurpose.DISCUSSION;
            case CONCLUSION_DRAFT -> SectionSemanticPurpose.CONCLUSIONS;
            case RECOMMENDATION_DRAFT -> SectionSemanticPurpose.RECOMMENDATIONS;
            case THEORETICAL_FRAMEWORK_DRAFT -> SectionSemanticPurpose.THEORETICAL_FRAMEWORK;
            case CONCEPTUAL_FRAMEWORK_DRAFT -> SectionSemanticPurpose.CONCEPTUAL_FRAMEWORK;
            default -> SectionSemanticPurpose.CUSTOM;
        };
        String prompt=java.util.Objects.toString(request.promptText(),"")+selector.select(c,purpose,request.queryOrInstruction())
            +AcademicDocumentPolicy.guidance(c.documentType())+AcademicSectionPolicies.evidenceContract(purpose);
        return new AiTaskRequest(request.taskType(),request.userId(),request.workspaceId(),request.projectId(),request.queryOrInstruction(),prompt,request.retrievalScope(),request.evidenceBundle(),request.expectedOutputType(),request.externalResearchContentEnabled());
    }
}
