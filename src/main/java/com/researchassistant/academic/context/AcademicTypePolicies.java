package com.researchassistant.academic.context;

import com.researchassistant.project.entity.*;
import java.util.*;

/** Add policies here or contribute an override; unknown project types retain the universal policy. */
public final class AcademicTypePolicies {
    private AcademicTypePolicies() {}
    public record Policy(String name, String guidance, Set<String> recommendedDetails) {}
    private static final Policy GENERAL = new Policy("GENERAL", "Use the supplied problem, approach, activities, context, resources, constraints and evaluation criteria. Infer no specialist discipline, tools, participants or methods.",Set.of("Methods","Resources","Tools","Data Sources","Constraints","Evaluation Criteria"));
    private static final Map<AcademicProjectType,Policy> POLICIES = Map.of(
        AcademicProjectType.SOFTWARE_SYSTEM_DEVELOPMENT,new Policy("SOFTWARE", "Use declared users, requirements, architecture, technologies, testing and deployment decisions. Do not invent a technology stack or empirical study design.",Set.of("Technologies","Tools","Requirements","Evaluation Criteria")),
        AcademicProjectType.ENGINEERING_PROJECT,new Policy("ENGINEERING", "Use supplied design criteria, materials, components, standards, calculations, prototype methods and performance evidence. Do not assume software development or participant sampling.",Set.of("Materials","Design Criteria","Standards","Performance Requirements","Testing Method")),
        AcademicProjectType.RESEARCH_BASED_PROJECT,new Policy("RESEARCH", "Use the stated research design, methods, data sources, analysis and ethics. Population, sample and instruments apply only when supplied or required; never invent them.",Set.of("Research Design","Study Population","Sampling Technique","Data Collection Method","Analysis Method","Ethics")),
        AcademicProjectType.BUSINESS_PROJECT,new Policy("BUSINESS", "Use supplied market/customer context, value proposition, operations, revenues, costs and evaluation. Financial projections remain proposed and must identify their assumptions.",Set.of("Target Market","Value Proposition","Revenue Model","Costs","Operational Constraints","Evaluation Criteria")));
    public static Policy resolve(AcademicWorkspaceType workspace, AcademicProjectType type) {
        if(workspace==AcademicWorkspaceType.COURSEWORK)return new Policy("COURSEWORK","Follow the assignment/template, argument, case evidence and citation requirements. Do not require a gap, population, sample, architecture or empirical results unless the assignment explicitly calls for them.",Set.of("Assignment Focus","Approach","Case Context","Data Sources","Assessment Criteria"));
        if(workspace==AcademicWorkspaceType.ACADEMIC_RESEARCH && (type==null||type==AcademicProjectType.GENERAL_ACADEMIC_PROJECT))return POLICIES.get(AcademicProjectType.RESEARCH_BASED_PROJECT);
        return type==null?GENERAL:POLICIES.getOrDefault(type,GENERAL);
    }
}
