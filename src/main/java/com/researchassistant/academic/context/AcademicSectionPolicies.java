package com.researchassistant.academic.context;

import com.researchassistant.analysis.entity.*;
import com.researchassistant.analysis.service.AcademicDocumentPolicy;
import com.researchassistant.project.entity.AcademicWorkspaceType;
import java.util.Set;

public final class AcademicSectionPolicies {
    private AcademicSectionPolicies() {}
    public static SectionGenerationPolicy resolve(SectionSemanticPurpose purpose,SectionGenerationPolicy requested,String documentType,AcademicWorkspaceType workspace) {
        var p=purpose==null?SectionSemanticPurpose.CUSTOM:purpose;
        var policy=requested==null?p.defaultPolicy():requested;
        if(policy==SectionGenerationPolicy.DETERMINISTIC||policy==SectionGenerationPolicy.USER_AUTHORED_FRONT_MATTER||policy==SectionGenerationPolicy.SOURCE_GROUNDED_AI)return policy;
        if(AcademicDocumentPolicy.proposal(documentType)&&Set.of(SectionSemanticPurpose.IMPLEMENTATION,SectionSemanticPurpose.TESTING,SectionSemanticPurpose.CONCLUSIONS,SectionSemanticPurpose.RECOMMENDATIONS).contains(p))return SectionGenerationPolicy.PROJECT_DERIVED_AI;
        if(workspace==AcademicWorkspaceType.COURSEWORK&&Set.of(SectionSemanticPurpose.DISCUSSION,SectionSemanticPurpose.CONCLUSIONS,SectionSemanticPurpose.RECOMMENDATIONS).contains(p))return SectionGenerationPolicy.CONTEXTUAL_AI;
        if(workspace!=AcademicWorkspaceType.COURSEWORK&&!AcademicDocumentPolicy.proposal(documentType)&&Set.of(SectionSemanticPurpose.IMPLEMENTATION,SectionSemanticPurpose.TESTING,SectionSemanticPurpose.FINDINGS,SectionSemanticPurpose.DISCUSSION,SectionSemanticPurpose.CONCLUSIONS).contains(p))return SectionGenerationPolicy.PROJECT_EVIDENCE_REQUIRED;
        if(Set.of(SectionSemanticPurpose.METHODOLOGY,SectionSemanticPurpose.CONCEPTUAL_FRAMEWORK,SectionSemanticPurpose.SIGNIFICANCE).contains(p))return SectionGenerationPolicy.CONTEXTUAL_AI;
        return policy;
    }
    public static String evidenceContract(SectionSemanticPurpose purpose) {
        return switch(purpose==null?SectionSemanticPurpose.CUSTOM:purpose) {
            case BACKGROUND -> "Use credible broad-to-specific context evidence; cite external factual claims selectively and accurately.";
            case PROBLEM_STATEMENT -> "Use project-defined need and high-value evidence showing that the problem exists; do not duplicate the literature review.";
            case OBJECTIVES,RESEARCH_QUESTIONS,HYPOTHESES,SCOPE,SYSTEM_REQUIREMENTS,SYSTEM_DESIGN -> "Project facts and approved decisions are primary. Do not force citations into chosen scope, objectives or design decisions. External claims still require evidence.";
            case LITERATURE_REVIEW,THEORETICAL_FRAMEWORK,RELATED_SYSTEMS,RESEARCH_GAP -> "Require strong source grounding and claim-to-evidence bindings. Synthesize multiple relevant references when available. Never infer named systems' features or universal absence.";
            case METHODOLOGY,POPULATION_SAMPLING,DATA_COLLECTION_METHOD,RESEARCH_INSTRUMENT,CONCEPTUAL_FRAMEWORK,SIGNIFICANCE -> "Combine supplied project decisions with appropriate methodological/conceptual literature. Missing population, tools, materials or methods remain unknown, never invented.";
            case IMPLEMENTATION,TESTING,FINDINGS -> "Actual project records are primary; literature and planned brief values cannot establish execution, measurements or outcomes.";
            case DISCUSSION -> "Interpret actual findings or the coursework argument and compare with relevant cited literature. Invent no observations.";
            case CONCLUSIONS,RECOMMENDATIONS -> "Derive conclusions from the supplied argument, findings and objectives; proposals summarize intended contribution. Introduce no unsupported new facts.";
            default -> "Use template structure and relevant project context. External scholarly claims require evidence; project decisions and temporary instructions are not external proof.";
        };
    }
}
