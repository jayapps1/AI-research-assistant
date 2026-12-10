package com.researchassistant.project.dto;

import java.util.*;

/** Project decisions are context, never independent scholarly or verified completion evidence. */
public final class ProjectBriefContext {
    private ProjectBriefContext() {}
    public static List<String> conflicts(ProjectBriefDto brief) {
        Map<String,String> known=new HashMap<>();
        put(known,"location",brief.projectContext()); put(known,"problem",brief.problemBeingAddressed());
        put(known,"solution",brief.proposedSolution()); put(known,"scope",brief.scope());
        put(known,"output",brief.expectedOutput());
        List<String> conflicts=new ArrayList<>();
        for(var field:brief.customDetails()) {
            if(field.values().isEmpty())continue;
            String key=equivalent(field.label()), value=String.join("; ",field.values());
            String existing=known.putIfAbsent(key,value);
            if(existing!=null&&!existing.equalsIgnoreCase(value))
                conflicts.add(field.label()+" conflicts with another project detail ("+existing+" / "+value+"). Review both values.");
        }
        return List.copyOf(conflicts);
    }
    private static void put(Map<String,String> map,String key,String value) { if(value!=null&&!value.isBlank())map.put(key,value.trim()); }
    private static String equivalent(String label) {
        String key=label.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]","");
        return switch(key) {
            case "location","projectlocation","projectcontext","studyarea","studycontext","country" -> "location";
            case "problem","problembeingaddressed","researchproblem" -> "problem";
            case "solution","proposedsolution" -> "solution";
            case "scope","projectscope" -> "scope";
            case "output","expectedoutput","expectedoutputsummary" -> "output";
            default -> key;
        };
    }
    public static String summary(ProjectBriefDto b,String semanticPurpose) {
        var out=new StringBuilder();
        append(out,"Development Type",b.developmentType()); append(out,"Problem",b.problemBeingAddressed());
        append(out,"Proposed Solution",b.proposedSolution()); append(out,"Target Users",b.targetUsers());
        append(out,"Planned Features / Activities",b.coreFeatures()); append(out,"Scope",b.scope());
        append(out,"Scope Boundaries",b.scopeBoundaries()); append(out,"Project Context",b.projectContext());
        append(out,"Expected Output",b.expectedOutput()); append(out,"Expected Outputs",b.expectedOutputs());
        append(out,"Expected Impacts",b.expectedImpacts()); append(out,"Revenue Streams",b.revenueStreams()); append(out,"Stakeholders",b.stakeholders());
        for(var field:b.customDetails()) {
            if(field.values().isEmpty())continue;
            if(!relevant(field,semanticPurpose))continue;
            append(out,field.label()+" ["+field.status()+ (field.category()==null?"":", "+field.category())+"]",field.values());
        }
        if(!conflicts(b).isEmpty())append(out,"REVIEW REQUIRED",conflicts(b));
        return out.toString();
    }
    private static boolean relevant(ProjectBriefDto.Detail field,String purpose) {
        if(purpose==null||"CUSTOM".equals(purpose))return true;
        String label=field.label().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]","");
        boolean method=contains(label,"researchdesign","studypopulation","researchpopulation","sampling","datacollection",
                "researchinstrument","method","analysissoftware","analysistechnique");
        boolean technology=contains(label,"programminglanguage","frontend","backend","framework","database","developmenttool",
                "programmingtool","technology","softwaretool","networkenvironment","protocol","operatingsystem","aimodel",
                "modelarchitecture","deployment","sensor","material","equipment");
        if(!method&&!technology && (Set.of("location","problem","solution","scope","output").contains(equivalent(field.label()))
                ||contains(label,"targetuser","beneficiar","stakeholder","expectedimpact","projectscope","scopebound")))return true;
        String category=Objects.toString(field.category(),"").toUpperCase(Locale.ROOT);
        if(!method&&!technology) {
            method=Set.of("METHOD","DATA SOURCE","DATA_SOURCE","EVALUATION").contains(category);
            technology=Set.of("TECHNOLOGY","TOOL","MATERIAL").contains(category);
        }
        if(method)return Set.of("METHODOLOGY","POPULATION_SAMPLING","DATA_COLLECTION_METHOD","RESEARCH_INSTRUMENT",
                "TESTING","SCOPE","SYSTEM_REQUIREMENTS").contains(purpose);
        if(technology)return Set.of("METHODOLOGY","SYSTEM_REQUIREMENTS","SYSTEM_DESIGN","IMPLEMENTATION","TESTING",
                "DATA_COLLECTION_METHOD","RESEARCH_INSTRUMENT","SCOPE","APPENDIX").contains(purpose);
        // Unknown titles remain unrestricted project data. Include them in project-derived planning/design,
        // rather than dumping arbitrary decisions into background, literature or problem evidence prompts.
        return Set.of("METHODOLOGY","SYSTEM_REQUIREMENTS","SYSTEM_DESIGN","IMPLEMENTATION","TESTING","SCOPE",
                "OBJECTIVES","RESEARCH_QUESTIONS","CONCEPTUAL_FRAMEWORK","APPENDIX").contains(purpose);
    }
    private static boolean contains(String label,String... concepts) {
        return Arrays.stream(concepts).anyMatch(label::contains);
    }
    private static void append(StringBuilder out,String name,Object value) {
        if(value==null||value.toString().isBlank()||value instanceof Collection<?> c&&c.isEmpty())return;
        out.append(name).append(": ").append(value instanceof Collection<?> c?String.join("; ",c.stream().map(Object::toString).toList()):value).append('\n');
    }
}
