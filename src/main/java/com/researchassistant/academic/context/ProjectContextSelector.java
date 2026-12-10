package com.researchassistant.academic.context;

import com.researchassistant.analysis.entity.SectionSemanticPurpose;
import com.researchassistant.project.dto.*;
import com.researchassistant.project.entity.AcademicWorkspaceType;
import org.springframework.stereotype.Component;
import java.util.*;

/** The same relevance selector is used by sections, nested nodes and other academic task entry points. */
@Component
public class ProjectContextSelector {
    private static final Set<SectionSemanticPurpose> APPROACH=Set.of(SectionSemanticPurpose.METHODOLOGY,SectionSemanticPurpose.POPULATION_SAMPLING,SectionSemanticPurpose.DATA_COLLECTION_METHOD,SectionSemanticPurpose.RESEARCH_INSTRUMENT,SectionSemanticPurpose.SYSTEM_DESIGN,SectionSemanticPurpose.SYSTEM_REQUIREMENTS,SectionSemanticPurpose.IMPLEMENTATION,SectionSemanticPurpose.TESTING,SectionSemanticPurpose.APPENDIX,SectionSemanticPurpose.CUSTOM);
    private static final Set<SectionSemanticPurpose> PURPOSE=Set.of(SectionSemanticPurpose.OBJECTIVES,SectionSemanticPurpose.RESEARCH_QUESTIONS,SectionSemanticPurpose.HYPOTHESES,SectionSemanticPurpose.SCOPE,SectionSemanticPurpose.SIGNIFICANCE,SectionSemanticPurpose.CONCEPTUAL_FRAMEWORK,SectionSemanticPurpose.CUSTOM);
    public String select(AcademicProjectContext c, SectionSemanticPurpose purpose, String guidance) {
        SectionSemanticPurpose p=purpose==null?SectionSemanticPurpose.CUSTOM:purpose;
        var out=new StringBuilder("\nCANONICAL PROJECT CONTEXT (project decisions, not external scholarly proof):\n");
        add(out,"PROJECT IDENTITY",c.title());add(out,"Workspace Type",c.workspaceType());add(out,"Project Type",c.projectType());add(out,"Document Type",c.documentType());
        add(out,"Project Description",c.description());c.institution().forEach((key,value)->add(out,key,value));
        add(out,"TYPE POLICY",AcademicTypePolicies.resolve(c.workspaceType(),c.projectType()).guidance());
        for(var decision:c.decisions())if(decision.status().equals("APPROVED")&&relevant(new ProjectBriefDto.Detail(decision.label(),decision.value()),p,guidance))add(out,"USER-APPROVED DECISION / "+decision.label(),decision.value());
        out.append("AI suggestions, source-derived recommendations and template-required but unapproved choices are not project decisions. Never fill absent methods, sample sizes, dates or results by assumption.\n");
        add(out,"PROJECT PURPOSE / Problem",c.problem());add(out,"Project Aim",c.aim());
        if(PURPOSE.contains(p)||APPROACH.contains(p)||Set.of(SectionSemanticPurpose.BACKGROUND,SectionSemanticPurpose.PROBLEM_STATEMENT,SectionSemanticPurpose.RESEARCH_GAP,SectionSemanticPurpose.CONCLUSIONS,SectionSemanticPurpose.DISCUSSION).contains(p)) {
            add(out,"Stored Objectives",c.objectives().stream().map(AcademicProjectContext.Artifact::text).toList());
            add(out,"Stored Questions",c.questions().stream().map(AcademicProjectContext.Artifact::text).toList());
        }
        if(p==SectionSemanticPurpose.HYPOTHESES||p==SectionSemanticPurpose.METHODOLOGY||p==SectionSemanticPurpose.FINDINGS||p==SectionSemanticPurpose.DISCUSSION)add(out,"Hypotheses (where supplied)",c.hypotheses().stream().map(AcademicProjectContext.Artifact::text).toList());
        if(APPROACH.contains(p)||p==SectionSemanticPurpose.DISCUSSION)add(out,"Recorded Methodology",c.methodology());
        if(Set.of(SectionSemanticPurpose.FINDINGS,SectionSemanticPurpose.DISCUSSION,SectionSemanticPurpose.CONCLUSIONS,SectionSemanticPurpose.ABSTRACT).contains(p))add(out,"RECORDED RESULT EVIDENCE (use only supported findings)",c.evidence().results());
        if(Set.of(SectionSemanticPurpose.IMPLEMENTATION,SectionSemanticPurpose.SYSTEM_DESIGN,SectionSemanticPurpose.CONCLUSIONS,SectionSemanticPurpose.ABSTRACT).contains(p))add(out,"ACTUAL IMPLEMENTATION / OUTPUT RECORDS",c.evidence().implementation());
        if(Set.of(SectionSemanticPurpose.TESTING,SectionSemanticPurpose.DISCUSSION,SectionSemanticPurpose.CONCLUSIONS,SectionSemanticPurpose.ABSTRACT).contains(p))add(out,"ACTUAL TEST / EVALUATION RECORDS",c.evidence().tests());
        var b=c.brief();
        if(b!=null) {
            add(out,"Problem / Need",b.problemBeingAddressed());add(out,"BOUNDARIES / Scope",b.scope());add(out,"Scope Boundaries",b.scopeBoundaries());add(out,"PROJECT CONTEXT / Location",b.projectContext());
            if(PURPOSE.contains(p)||APPROACH.contains(p)||p==SectionSemanticPurpose.CONCLUSIONS) {
                add(out,"Proposed Solution / Approach",b.proposedSolution());add(out,"PEOPLE / STAKEHOLDERS",b.targetUsers());add(out,"Stakeholders",b.stakeholders());
                add(out,"ACTIVITIES / COMPONENTS (planned)",b.coreFeatures());add(out,"EXPECTED OUTPUTS",b.expectedOutput());add(out,"Expected Outputs",b.expectedOutputs());add(out,"EXPECTED IMPACT",b.expectedImpacts());
            }
            if(APPROACH.contains(p)&&AcademicTypePolicies.resolve(c.workspaceType(),c.projectType()).name().equals("SOFTWARE"))add(out,"Development Type",b.developmentType());
            if((PURPOSE.contains(p)||APPROACH.contains(p))&&Set.of("SOFTWARE","BUSINESS").contains(AcademicTypePolicies.resolve(c.workspaceType(),c.projectType()).name()))add(out,"Revenue Model",b.revenueStreams());
            for(var detail:b.customDetails())if(!detail.values().isEmpty()&&relevant(detail,p,guidance))add(out,"CUSTOM DETAILS / "+detail.label()+" ["+detail.status()+"]",detail.values());
            add(out,"CONFLICTS REQUIRING REVIEW",b.getConflicts());
        }
        if(c.workspaceType()!=AcademicWorkspaceType.COURSEWORK||p==SectionSemanticPurpose.RESEARCH_GAP)add(out,"Approved Gap",c.approvedGap());
        if(!c.approvedContent().isEmpty()) {
            add(out,"APPROVED PREVIOUS CONTENT (continuity; do not repeat verbatim)",c.approvedContent().stream().filter(a->!a.text().isBlank()).filter(a->p==SectionSemanticPurpose.CONCLUSIONS||p==SectionSemanticPurpose.DISCUSSION||p==SectionSemanticPurpose.ABSTRACT||a.purpose().equals(p.name())||a.purpose().equals("PROBLEM_STATEMENT")||a.purpose().equals("OBJECTIVES")).limit(8).map(a->a.heading()+": "+a.text().substring(0,Math.min(1200,a.text().length()))).toList());
        }
        out.append("Only populated values are approved project information. Empty or absent fields are unknown. Custom statuses are user declarations, not verified results. Template instructions control structure; project facts define scope; scholarly evidence supports external claims; temporary instructions affect this request only.\n");
        return out.toString();
    }
    public String summary(AcademicProjectContext c) { return select(c,SectionSemanticPurpose.CUSTOM,""); }
    public boolean relevant(ProjectBriefDto.Detail d,SectionSemanticPurpose purpose,String guidance) {
        String label=d.label().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]","");
        boolean method=contains(label,"methodology","method","sampling","population","instrument","researchdesign","datacollection","analysismethod","analysissoftware","ethics");
        boolean resource=contains(label,"programming","frontend","backend","framework","database","technology","technologies","material","equipment","sensor","protocol","networkenvironment","deployment","operatingsystem","aimodel","tool","resource","standard","construction");
        boolean operational=contains(label,"revenue","cost","valueproposition","marketsegment","operations");
        boolean scope=contains(label,"location","studyarea","studycontext","scope","beneficiar","stakeholder","targetuser","participant","constraint");
        if(scope&&!method&&!resource)return true;
        if(method)return Set.of(SectionSemanticPurpose.METHODOLOGY,SectionSemanticPurpose.POPULATION_SAMPLING,SectionSemanticPurpose.DATA_COLLECTION_METHOD,SectionSemanticPurpose.RESEARCH_INSTRUMENT,SectionSemanticPurpose.TESTING,SectionSemanticPurpose.APPENDIX,SectionSemanticPurpose.CUSTOM).contains(purpose);
        if(resource)return APPROACH.contains(purpose)||purpose==SectionSemanticPurpose.SCOPE;
        if(operational)return PURPOSE.contains(purpose)||APPROACH.contains(purpose);
        // Unknown names remain extensible. A template can explicitly request that project detail.
        boolean requested=guidance!=null&&guidance.toLowerCase(Locale.ROOT).contains(d.label().toLowerCase(Locale.ROOT));
        return APPROACH.contains(purpose)||PURPOSE.contains(purpose)||requested;
    }
    private boolean contains(String value,String... words){return Arrays.stream(words).anyMatch(value::contains);}
    private void add(StringBuilder out,String key,Object value) {
        if(value==null||value.toString().isBlank()||value instanceof Collection<?> list&&list.isEmpty())return;
        out.append(key).append(": ").append(value instanceof Collection<?> list?String.join("; ",list.stream().map(Object::toString).toList()):value).append('\n');
    }
}
