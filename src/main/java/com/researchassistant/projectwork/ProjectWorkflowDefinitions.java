package com.researchassistant.projectwork;

import com.researchassistant.project.entity.*;
import com.researchassistant.template.dto.TemplateIntelligence.*;
import com.researchassistant.template.dto.TemplateIntelligence.Module;
import com.researchassistant.analysis.entity.SectionSemanticPurpose;
import java.util.*;

/** The single backend vocabulary for operational module capabilities. Template modules select from this vocabulary. */
public final class ProjectWorkflowDefinitions {
    private ProjectWorkflowDefinitions() {}
    public record Definition(String key,String label,String editor,String description,List<String> decisionLabels,List<String> checks,
        List<SectionSemanticPurpose> purposes,List<String> evidenceTypes) {}
    private static Definition d(String key,String label,String editor,String description,List<String> labels,List<String> checks,
        List<SectionSemanticPurpose> purposes,String... evidence) {return new Definition(key,label,editor,description,labels,checks,purposes,List.of(evidence));}
    public static Definition definition(Module m) {
        String key=key(m.key(),m.label());
        return switch(key) {
            case "OVERVIEW" -> d(key,m.label(),"OVERVIEW","Define the project and review saved objectives, scope and institutional context.",List.of(),List.of("DEFINITION","OBJECTIVES","SCOPE"),List.of(SectionSemanticPurpose.BACKGROUND,SectionSemanticPurpose.PROBLEM_STATEMENT,SectionSemanticPurpose.OBJECTIVES,SectionSemanticPurpose.SCOPE));
            case "REQUIREMENTS" -> d(key,m.label(),"REQUIREMENTS","Record requirements, constraints, actors and use cases. Planned features remain planned.",List.of(),List.of("REQUIREMENTS"),List.of(SectionSemanticPurpose.SYSTEM_REQUIREMENTS));
            case "SYSTEM_DESIGN" -> d(key,m.label(),"DECISIONS","Reuse approved architecture decisions and project design notes.",List.of("Architecture Pattern","System Architecture","System Components","Component Responsibilities","Communication / Integration","Security Boundaries","UI / User Flow","Deployment Architecture","Technology / Tools"),List.of("DESIGN"),List.of(SectionSemanticPurpose.SYSTEM_DESIGN),"ARCHITECTURE_DIAGRAM");
            case "DATABASE" -> d(key,m.label(),"DECISIONS","Document database choices, entities, relationships and schema notes in project decisions.",List.of("Database Technology","Database Entities","Database Relationships","Schema Notes","Normalization Decisions","Data Dictionary","Migration Strategy"),List.of("DATABASE"),List.of(SectionSemanticPurpose.SYSTEM_DESIGN),"ER_DIAGRAM");
            case "IMPLEMENTATION" -> d(key,m.label(),"IMPLEMENTATION","Track actual implementation separately from proposed project features.",List.of(),List.of("IMPLEMENTATION"),List.of(SectionSemanticPurpose.IMPLEMENTATION),"SCREENSHOT","SYSTEM_OUTPUT");
            case "TESTING" -> d(key,m.label(),"TESTING","Record expected and actual test results explicitly and link existing project evidence.",List.of(),List.of("TESTING"),List.of(SectionSemanticPurpose.TESTING),"TEST_RESULT");
            case "EVIDENCE" -> d(key,m.label(),"EVIDENCE","Reuse project evidence and see its report destinations. Generated illustrations are identified separately.",List.of(),List.of("EVIDENCE"),List.of());
            case "STUDY_SETUP" -> d(key,m.label(),"LEGACY_SETUP","Edit existing topic, objectives, research questions and hypotheses.",List.of(),List.of("DEFINITION","OBJECTIVES"),List.of(SectionSemanticPurpose.OBJECTIVES,SectionSemanticPurpose.PROBLEM_STATEMENT));
            case "RESEARCH_DESIGN" -> d(key,m.label(),"LEGACY_DESIGN","Use the saved research design and existing methodology generation workflow.",List.of(),List.of("METHODOLOGY"),List.of(SectionSemanticPurpose.METHODOLOGY));
            case "POPULATION_SAMPLING" -> d(key,m.label(),"LEGACY_DESIGN","Review saved population and sampling information. Existing research-design tools remain available.",List.of(),List.of("POPULATION","SAMPLING"),List.of(SectionSemanticPurpose.POPULATION_SAMPLING));
            case "INSTRUMENT" -> d(key,m.label(),"LEGACY_INSTRUMENTS","Use questionnaires, interview guides and existing instrument-generation entry points.",List.of(),List.of("INSTRUMENT"),List.of(SectionSemanticPurpose.RESEARCH_INSTRUMENT));
            case "DATA_COLLECTION" -> d(key,m.label(),"LEGACY_DATA","Review collection records and use the existing collection tools.",List.of(),List.of("COLLECTION"),List.of(SectionSemanticPurpose.DATA_COLLECTION_METHOD));
            case "PARTICIPANTS" -> d(key,m.label(),"LEGACY_DATA","Review participant and data-collection state using existing research tools.",List.of(),List.of("PARTICIPANTS"),List.of(SectionSemanticPurpose.POPULATION_SAMPLING));
            case "DATASET" -> d(key,m.label(),"DATASETS","Inspect dataset metadata and open the existing dataset workbench; raw records are not loaded here.",List.of(),List.of("DATASET"),List.of(SectionSemanticPurpose.FINDINGS));
            case "CODING_PREPARATION" -> d(key,m.label(),"NOTES","Record coding preparation notes. Automated qualitative coding is unavailable; these notes do not perform analysis.",List.of("Coding Preparation"),List.of("NOTES"),List.of(SectionSemanticPurpose.METHODOLOGY));
            case "BRIEF" -> d(key,m.label(),"OVERVIEW","Use existing coursework instructions and the project brief.",List.of(),List.of("DEFINITION"),List.of(SectionSemanticPurpose.BACKGROUND));
            case "DRAFT_WORK" -> d(key,m.label(),"REPORT","Continue drafting in the existing report editor. Unsaved AI previews do not count as report coverage.",List.of(),List.of("REPORT_CONTENT"),List.of());
            case "MATERIALS" -> d(key,m.label(),"DECISIONS","Document materials and components without duplicating project facts.",List.of("Materials","Components","Design Criteria"),List.of("NOTES"),List.of(SectionSemanticPurpose.SYSTEM_DESIGN));
            case "BUSINESS_MODEL" -> d(key,m.label(),"DECISIONS","Review the project's approved business-model decisions.",List.of("Business Model","Value Proposition","Revenue Model","Operating Costs"),List.of("NOTES"),List.of(SectionSemanticPurpose.SYSTEM_DESIGN));
            default -> d(key,m.label(),"NOTES","Record project notes and review template destinations. No unsupported execution capability is implied.",List.of(m.label()),List.of("NOTES"),m.sectionPurposes()==null?List.of():m.sectionPurposes());
        };
    }
    private static String key(String supplied,String label) {
        String k=Objects.toString(supplied,"").toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+","_");
        if(k.matches("[0-9]+")||k.isBlank())k=Objects.toString(label,"").toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+","_");
        return switch(k) {
            case "PROJECT_DEFINITION","STUDY_SETUP"->"STUDY_SETUP";
            case "DESIGN","PROCESS_DESIGN"->"SYSTEM_DESIGN";
            case "DATABASE_DESIGN"->"DATABASE";
            case "EVALUATION","MEASUREMENTS"->"TESTING";
            case "POPULATION_SAMPLING","POPULATION___SAMPLING"->"POPULATION_SAMPLING";
            case "RESEARCH_INSTRUMENT","INTERVIEW_OBSERVATION_PROTOCOL","INTERVIEW_PROTOCOL"->"INSTRUMENT";
            case "DRAFTING","DRAFT_WORK"->"DRAFT_WORK";
            case "MATERIALS_COMPONENTS","MATERIALS___COMPONENTS"->"MATERIALS";
            case "IMPLEMENTATION_PLAN"->"IMPLEMENTATION";
            case "DATA_PREPARATION"->"DATASET";
            default->k;
        };
    }
    private static Module m(String key,String label,boolean required) {return new Module(key,label,required,List.of(),List.of(),List.of());}
    public static List<Module> resolve(ResearchProject p,Profile profile,String design) {
        List<Module> declared=profile==null||profile.projectWorkModules()==null?List.of():profile.projectWorkModules();
        boolean qualitative=(Objects.toString(p.getResearchType(), "")+Objects.toString(design, "")).toUpperCase(Locale.ROOT).matches(".*(QUALITATIVE|PHENOMENOLOG|GROUNDED|ETHNOGRAPH).*");
        String researchContext=(Objects.toString(p.getResearchType(), "")+Objects.toString(design, "")).toUpperCase(Locale.ROOT);
        boolean quantitative=researchContext.matches(".*(QUANTITATIVE|SURVEY|EXPERIMENTAL|CORRELATIONAL).*");
        boolean literature=researchContext.matches(".*(LITERATURE|SYSTEMATIC_REVIEW|SCOPING_REVIEW|DOCUMENT_REVIEW).*");
        boolean researchProject=p.getWorkspaceType()==AcademicWorkspaceType.ACADEMIC_RESEARCH || p.getAcademicProjectType()==AcademicProjectType.RESEARCH_BASED_PROJECT;
        boolean genericProject = profile != null && (profile.supportedProjectTypes()==null || profile.supportedProjectTypes().isEmpty())
            && profile.supportedWorkspaceTypes()!=null && profile.supportedWorkspaceTypes().contains(AcademicWorkspaceType.ACADEMIC_PROJECT)
            && p.getAcademicProjectType()!=null && Set.of(AcademicProjectType.SOFTWARE_SYSTEM_DEVELOPMENT,AcademicProjectType.ENGINEERING_PROJECT,AcademicProjectType.BUSINESS_PROJECT,AcademicProjectType.RESEARCH_BASED_PROJECT).contains(p.getAcademicProjectType());
        if(!declared.isEmpty() && !genericProject) {
            var normalized=declared.stream().map(ProjectWorkflowDefinitions::enrich).toList();
            boolean adaptableResearch=researchProject && (profile.supportedResearchTypes()==null || profile.supportedResearchTypes().isEmpty()) && (profile.supportedMethodologies()==null || profile.supportedMethodologies().isEmpty());
            if(literature && adaptableResearch) return literatureModules();
            if(adaptableResearch && !qualitative && !quantitative) return withEvidence(normalized.stream().map(module -> Set.of("POPULATION_SAMPLING","INSTRUMENT","DATA_COLLECTION","DATASET").contains(module.key()) ? new Module(module.key(),module.label(),false,module.sectionPurposes(),module.expectedEvidenceTypes(),module.expectedAnalysisCapabilities()):module).toList());
            if(qualitative && adaptableResearch) {
                var adapted=new ArrayList<Module>();
                for(var module:normalized) adapted.add(switch(module.key()) {
                    case "POPULATION_SAMPLING"->enrich(m("PARTICIPANTS","Participants",module.required()));
                    case "INSTRUMENT"->enrich(m("INSTRUMENT","Interview / Observation Protocol",module.required()));
                    case "DATA_COLLECTION"->enrich(m("CODING_PREPARATION","Coding Preparation",false));
                    case "DATASET"->enrich(m("DATASET","Data Preparation",false));
                    default->module;
                });
                return withEvidence(adapted);
            }
            return withEvidence(normalized);
        }
        List<Module> fallback;
        if(p.getWorkspaceType()==AcademicWorkspaceType.COURSEWORK)
            fallback=List.of(m("BRIEF","Brief",true),m("OUTLINE","Outline",true),m("RESEARCH_NOTES","Research Notes",false),m("DRAFT_WORK","Draft Work",true),m("EVIDENCE","Evidence",false));
        else if(researchProject) {
            if(literature)return literatureModules();
            fallback=qualitative?List.of(m("STUDY_SETUP","Study Setup",true),m("RESEARCH_DESIGN","Research Design",true),m("PARTICIPANTS","Participants",true),m("INSTRUMENT","Interview / Observation Protocol",true),m("DATASET","Data Preparation",false),m("CODING_PREPARATION","Coding Preparation",false),m("EVIDENCE","Evidence",true)):
                List.of(m("STUDY_SETUP","Study Setup",true),m("RESEARCH_DESIGN","Research Design",true),m("POPULATION_SAMPLING","Population & Sampling",quantitative),m("INSTRUMENT","Research Instrument",quantitative),m("DATA_COLLECTION","Data Collection",quantitative),m("DATASET","Dataset",quantitative),m("EVIDENCE","Evidence",false));
        } else if(p.getAcademicProjectType()==AcademicProjectType.SOFTWARE_SYSTEM_DEVELOPMENT)
            fallback=List.of(m("OVERVIEW","Overview",true),m("REQUIREMENTS","Requirements",true),m("SYSTEM_DESIGN","System Design",true),m("DATABASE","Database",true),m("IMPLEMENTATION","Implementation",true),m("TESTING","Testing",true),m("EVIDENCE","Evidence",false));
        else if(p.getAcademicProjectType()==AcademicProjectType.ENGINEERING_PROJECT)
            fallback=List.of(m("OVERVIEW","Overview",true),m("REQUIREMENTS","Requirements",true),m("SYSTEM_DESIGN","Design",true),m("MATERIALS","Materials / Components",true),m("IMPLEMENTATION","Implementation",true),m("TESTING","Testing / Measurements",true),m("EVIDENCE","Evidence",false));
        else if(p.getAcademicProjectType()==AcademicProjectType.BUSINESS_PROJECT)
            fallback=List.of(m("OVERVIEW","Overview",true),m("REQUIREMENTS","Requirements",false),m("BUSINESS_MODEL","Business Model",true),m("SYSTEM_DESIGN","Process Design",true),m("IMPLEMENTATION","Implementation Plan",false),m("TESTING","Evaluation",false),m("EVIDENCE","Evidence",false));
        else fallback=List.of(m("OVERVIEW","Overview",true),m("REQUIREMENTS","Requirements",false),m("SYSTEM_DESIGN","Design",false),m("IMPLEMENTATION","Implementation",false),m("TESTING","Evaluation",false),m("EVIDENCE","Evidence",false));
        return fallback.stream().map(ProjectWorkflowDefinitions::enrich).toList();
    }
    private static List<Module> literatureModules() {
        return List.of(m("STUDY_SETUP","Study Setup",true),m("RESEARCH_DESIGN","Research Design",true),m("LITERATURE_NOTES","Literature Notes",false),m("EVIDENCE","Evidence",true)).stream().map(ProjectWorkflowDefinitions::enrich).toList();
    }
    private static List<Module> withEvidence(List<Module> modules) {
        if(modules.stream().anyMatch(m->m.key().equals("EVIDENCE")))return List.copyOf(modules);
        var result=new ArrayList<>(modules);result.add(enrich(m("EVIDENCE","Evidence",false)));return List.copyOf(result);
    }
    private static Module enrich(Module original) {
        var definition=definition(original);
        return new Module(definition.key(),original.label(),original.required(),
            original.sectionPurposes()==null||original.sectionPurposes().isEmpty()?definition.purposes():original.sectionPurposes(),
            original.expectedEvidenceTypes()==null?List.of():original.expectedEvidenceTypes(),
            original.expectedAnalysisCapabilities()==null?List.of():original.expectedAnalysisCapabilities());
    }
}
