package com.researchassistant.academic.quality;

import com.researchassistant.academic.context.*;
import com.researchassistant.analysis.entity.*;
import com.researchassistant.analysis.service.AcademicDocumentPolicy;
import com.researchassistant.project.entity.AcademicWorkspaceType;
import org.springframework.stereotype.Component;
import java.util.*;

/** Discipline-independent checks return findings for review; they never rewrite document content. */
@Component
public class AcademicQualityEngine {
    public record Section(UUID id,UUID parentId,UUID chapterId,String heading,SectionSemanticPurpose purpose,String text,boolean required,
            boolean generated,long citations,long traceBindings,String savedContext) {}
    public record Issue(String key,String severity,String code,String message,UUID artifactId,List<UUID> relatedIds) {}
    private final AcademicTextSimilarity similarity;
    public AcademicQualityEngine(AcademicTextSimilarity similarity){this.similarity=similarity;}
    public List<Issue> assess(AcademicProjectContext c,List<Section> sections,String fingerprint) {
        var issues=new ArrayList<Issue>();
        for(var s:sections) {
            String body=Objects.toString(s.text(),"");
            boolean container=sections.stream().anyMatch(child->s.id().equals(child.parentId()));
            if(s.required()&&body.isBlank()&&!container)add(issues,"ERROR","TEMPLATE_REQUIRED_SECTION_EMPTY","Complete the template-required section: "+s.heading()+".",s.id());
            if(body.isBlank())continue;
            var transitions=java.util.regex.Pattern.compile("(?im)(?:^|[.!?]\\s+)(furthermore|moreover|in addition|it is important to note|it is worth noting)\\b").matcher(body);
            var counts=new java.util.HashMap<String,Integer>();while(transitions.find())counts.merge(transitions.group(1).toLowerCase(java.util.Locale.ROOT),1,Integer::sum);
            if(counts.values().stream().anyMatch(n->n>=3))add(issues,"WARNING","REPEATED_FORMULAIC_TRANSITION","Review repeated transitions and vary paragraph openings; wording was not automatically replaced.",s.id());
            if(body.matches("(?is).*\\b(?:TODO|TBD|insert (?:figure|citation|text) here|Figure X\\.X)\\b.*"))add(issues,"WARNING","UNRESOLVED_DRAFT_PLACEHOLDER","Resolve draft placeholders and figure bindings before finalizing.",s.id());
            if(body.matches("(?s).*\\[E\\d+].*"))add(issues,"ERROR","INTERNAL_EVIDENCE_MARKER","Internal evidence identifiers remain in academic prose. Restore canonical reference bindings before finalization.",s.id());
            if(s.savedContext()!=null&&!s.savedContext().equals(fingerprint))add(issues,"WARNING","STALE_PROJECT_CONTEXT","Project facts, document type, template or evidence changed after this section was generated. Review it before regenerating; saved text has been preserved.",s.id());
            if(!AcademicDocumentPolicy.completionClaims(body).isEmpty()) {
                if(AcademicDocumentPolicy.proposal(c.documentType()))add(issues,"ERROR","PROPOSAL_COMPLETED_WORK_CLAIM","This proposal reports completed work. Review the project-attributed statement and use proposed/planned language; clearly attribute any prior-study findings.",s.id());
                else if(c.workspaceType()!=AcademicWorkspaceType.COURSEWORK&&!supportsCompletion(c,s.purpose()))add(issues,"ERROR","UNSUPPORTED_COMPLETED_WORK_CLAIM","A completed-work statement lacks actual project execution/results evidence. Add the relevant record or revise the claim; a planned custom detail or a scholarly paper is not proof of completion.",s.id());
            }
            boolean scholarly=Set.of(SectionSemanticPurpose.BACKGROUND,SectionSemanticPurpose.PROBLEM_STATEMENT,SectionSemanticPurpose.LITERATURE_REVIEW,SectionSemanticPurpose.THEORETICAL_FRAMEWORK,SectionSemanticPurpose.RESEARCH_GAP,SectionSemanticPurpose.RELATED_SYSTEMS).contains(s.purpose());
            if(scholarly&&externalClaims(body)&&s.citations()==0)add(issues,"WARNING","UNCITED_EXTERNAL_CLAIM","Review external factual/scholarly claims in this section and bind them to appropriate references. Chosen project scope and project decisions do not require artificial citations.",s.id());
            if(s.generated()&&scholarly&&s.citations()>s.traceBindings())add(issues,"WARNING","CLAIM_EVIDENCE_TRACE_REVIEW","Some generated citations lack a complete reference/chunk/evidence binding. Review claim support before finalizing.",s.id());
            if(s.purpose()==SectionSemanticPurpose.LITERATURE_REVIEW) {
                var caveats=java.util.regex.Pattern.compile("(?i)(?:does not (?:establish|prove|demonstrate)|may not (?:apply|generali[sz]e)|not directly applicable)").matcher(body);int count=0;while(caveats.find())count++;
                if(count>2)add(issues,"WARNING","REPEATED_LIMITATION_CAVEAT","The literature review repeatedly states applicability/evidence cautions. Review whether one clear limitation statement would allow more comparison and synthesis.",s.id());
            }
            if(s.purpose()==SectionSemanticPurpose.RESEARCH_GAP&&s.citations()==0)add(issues,"WARNING","GAP_EVIDENCE_REVIEW","The stated gap needs reviewed evidence. Bound it to supplied sources; do not assert universal absence.",s.id());
            if(body.matches("(?is).*\\b(?:no existing (?:system|platform)|no previous stud(?:y|ies)|no research (?:exists|has|on))\\b.*"))add(issues,"WARNING","UNBOUNDED_ABSENCE_CLAIM","An absence claim may exceed the reviewed evidence. Review its scope and supporting search coverage.",s.id());
            if(body.lines().anyMatch(line->line.matches("^#{1,6}\\s+.*")&&normalize(line.replaceFirst("^#+\\s*","")).equals(normalize(s.heading()))))add(issues,"WARNING","DUPLICATE_SECTION_HEADING","The section body repeats its template heading. Review the duplicate heading; it has not been removed.",s.id());
        }
        alignment(c,sections,issues);
        for(int i=0;i<sections.size();i++)for(int j=i+1;j<sections.size();j++) {
            var a=sections.get(i);var b=sections.get(j);
            if(Objects.equals(a.parentId(),b.parentId())&&Objects.equals(a.chapterId(),b.chapterId())&&normalize(a.heading()).equals(normalize(b.heading()))&&a.purpose()==b.purpose())addPair(issues,"DUPLICATE_HEADING","Two section nodes have the same heading and purpose. Review whether the template intends this repetition.",a.id(),b.id());
            if(a.text()!=null&&b.text()!=null&&similarity.score(a.text(),b.text())>.8
                    &&a.text().matches("(?is).*\\b(?:this|our|the proposed)\\s+(?:study|project|design|approach|system)\\b.*")
                    &&b.text().matches("(?is).*\\b(?:this|our|the proposed)\\s+(?:study|project|design|approach|system)\\b.*")
                    &&negated(a.text())!=negated(b.text()))addPair(issues,"CONTRADICTORY_PROJECT_STATEMENTS","Similar project statements differ in negation. Review the claimed scope/decision and any explicit planned-versus-actual distinction.",a.id(),b.id());
            if(similarity.repeated(a.text(),b.text()))addPair(issues,"SUBSTANTIAL_SECTION_REPETITION","Possible substantial semantic repetition between '"+a.heading()+"' and '"+b.heading()+"'. Compare their distinct purposes; no content was removed.",a.id(),b.id());
        }
        var paragraphs=new ArrayList<Map.Entry<UUID,String>>();
        for(var s:sections)for(String paragraph:Objects.toString(s.text(),"").split("\\n\\s*\\n"))if(paragraph.split("\\s+").length>=35)paragraphs.add(Map.entry(s.id(),paragraph));
        var paragraphPairs=new HashSet<String>();
        for(int i=0;i<paragraphs.size();i++)for(int j=i+1;j<paragraphs.size();j++) {
            var a=paragraphs.get(i);var b=paragraphs.get(j);String pair=a.getKey()+":"+b.getKey();
            if(!paragraphPairs.contains(pair)&&similarity.repeated(a.getValue(),b.getValue())) {paragraphPairs.add(pair);addPair(issues,"REPEATED_PARAGRAPH","Possible repeated/paraphrased paragraph. Review its role in each section, including legitimate quotations, before editing.",a.getKey(),b.getKey());}
        }
        if(c.brief()!=null)for(String conflict:c.brief().getConflicts())add(issues,"WARNING","PROJECT_FACT_CONFLICT",conflict,c.projectId());
        population(c,issues);typeSpecific(c,sections,issues);
        return issues.stream().collect(java.util.stream.Collectors.toMap(Issue::key,i->i,(a,b)->a,LinkedHashMap::new)).values().stream().toList();
    }
    public record QuestionLink(UUID id,String text,String basis) {}
    public record ObjectiveMapping(UUID id,String text,List<QuestionLink> questions) {}
    public List<ObjectiveMapping> mappings(AcademicProjectContext c,List<Section> sections) {
        var objectives=artifacts(c.objectives(),sections,SectionSemanticPurpose.OBJECTIVES);var questions=artifacts(c.questions(),sections,SectionSemanticPurpose.RESEARCH_QUESTIONS);
        return objectives.stream().map(o->new ObjectiveMapping(o.id(),o.text(),questions.stream().filter(q->o.id().equals(q.objectiveId())||similarity.alignment(o.text(),q.text())>=.55).map(q->new QuestionLink(q.id(),q.text(),o.id().equals(q.objectiveId())?"EXPLICIT_LINK":"SUGGESTED_SEMANTIC_MATCH")).toList())).toList();
    }
    private void alignment(AcademicProjectContext c,List<Section> sections,List<Issue> issues) {
        var objectives=artifacts(c.objectives(),sections,SectionSemanticPurpose.OBJECTIVES);
        var questions=artifacts(c.questions(),sections,SectionSemanticPurpose.RESEARCH_QUESTIONS);
        if(!objectives.isEmpty()&&!questions.isEmpty()) {
            var mapped=new HashSet<UUID>();
            for(var q:questions) {
                var matches=objectives.stream().filter(o->o.id().equals(q.objectiveId())||similarity.alignment(o.text(),q.text())>=.55).toList();
                if(matches.isEmpty())add(issues,"WARNING","UNMAPPED_QUESTION","Question is not clearly mapped to an objective: "+q.text()+" Review its link or wording.",q.id());
                matches.forEach(o->mapped.add(o.id()));
            }
            for(var o:objectives)if(!mapped.contains(o.id()))add(issues,"WARNING","UNMAPPED_OBJECTIVE","Objective has no clearly corresponding question: "+o.text()+" Review alignment; no question was invented.",o.id());
        }
        if(c.aim()!=null&&!c.aim().isBlank())for(var o:objectives)if(similarity.alignment(c.aim(),o.text())<.2)add(issues,"WARNING","AIM_OBJECTIVE_ALIGNMENT","Review whether this objective contributes to the stated aim: "+o.text(),o.id());
        for(var values:List.of(objectives,questions))for(int i=0;i<values.size();i++)for(int j=i+1;j<values.size();j++)if(similarity.score(values.get(i).text(),values.get(j).text())>=.88)addPair(issues,"DUPLICATE_DESIGN_ITEM","Two objectives/questions may express the same task. Review substantial overlap rather than adding unnecessary extra items.",values.get(i).id(),values.get(j).id());
    }
    private List<AcademicProjectContext.Artifact> artifacts(List<AcademicProjectContext.Artifact> existing,List<Section> sections,SectionSemanticPurpose purpose) {
        if(!existing.isEmpty())return existing;
        var result=new ArrayList<AcademicProjectContext.Artifact>();
        for(var s:sections)if(s.purpose()==purpose&&!Objects.toString(s.text(),"").isBlank()) {
            int index=0;for(String line:s.text().split("\\n+"))if(!line.isBlank()&&!line.startsWith("#"))result.add(new AcademicProjectContext.Artifact(UUID.nameUUIDFromBytes((s.id()+":"+index++).getBytes(java.nio.charset.StandardCharsets.UTF_8)),line.replaceFirst("^\\s*(?:[-*]|\\d+[.)])\\s*",""),null));
        }
        return result;
    }
    private void population(AcademicProjectContext c,List<Issue> issues) {
        if(c.brief()==null||!AcademicTypePolicies.resolve(c.workspaceType(),c.projectType()).name().equals("RESEARCH"))return;
        Long population=null,sample=null;
        for(var d:c.brief().customDetails()) {
            String name=normalize(d.label());String value=d.value();if(value==null||!value.matches("[0-9]+"))continue;
            try{if(name.equals("populationsize"))population=Long.valueOf(value);if(name.equals("samplesize"))sample=Long.valueOf(value);}catch(NumberFormatException ignored){ }
        }
        if(population!=null&&sample!=null&&sample>population)add(issues,"WARNING","POPULATION_SAMPLE_ALIGNMENT","The declared sample exceeds the declared population. Review the study design or explain replacement/longitudinal sampling.",c.projectId());
    }
    private void typeSpecific(AcademicProjectContext c,List<Section> sections,List<Issue> issues) {
        String kind=AcademicTypePolicies.resolve(c.workspaceType(),c.projectType()).name();
        if(AcademicDocumentPolicy.proposal(c.documentType())||c.workspaceType()==AcademicWorkspaceType.COURSEWORK)return;
        boolean evaluation=sections.stream().anyMatch(s->s.purpose()==SectionSemanticPurpose.TESTING&&!Objects.toString(s.text(),"").isBlank());
        if(evaluation&&c.evidence().testRecords()==0&&c.evidence().resultRecords()==0)add(issues,"WARNING",kind.equals("ENGINEERING")?"DESIGN_PERFORMANCE_EVIDENCE":kind.equals("SOFTWARE")?"REQUIREMENTS_TESTING_ALIGNMENT":"EVALUATION_EVIDENCE_REVIEW","Evaluation prose needs actual testing/results tied to the declared objectives and criteria.",c.projectId());
        if(kind.equals("BUSINESS")&&c.brief()!=null&&!c.brief().revenueStreams().isEmpty()&&c.objectives().isEmpty())add(issues,"WARNING","BUSINESS_OBJECTIVE_MODEL_ALIGNMENT","Review how the stated business/revenue model supports the project's aim, market need and evaluation objectives.",c.projectId());
    }
    private boolean negated(String text){return text.matches("(?is).*\\b(?:not|never|without)\\b.*");}
    private boolean supportsCompletion(AcademicProjectContext c,SectionSemanticPurpose p) {
        if(p==SectionSemanticPurpose.IMPLEMENTATION)return c.evidence().implementationRecords()>0;
        if(p==SectionSemanticPurpose.TESTING)return c.evidence().testRecords()>0;
        return c.evidence().resultsAvailable()||c.evidence().testRecords()>0||c.evidence().implementationRecords()>0;
    }
    private boolean externalClaims(String text){return text.matches("(?is).*(?:\\d+(?:\\.\\d+)?\\s*(?:%|percent)|research(?:ers)?\\s+(?:shows?|found|indicates?)|studies\\s+(?:show|found|indicate)|according to|the literature\\s+(?:shows|indicates)|reported that).*" );}
    private String normalize(String text){return Objects.toString(text,"").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]","");}
    private void add(List<Issue> out,String severity,String code,String message,UUID id){out.add(new Issue(code+":"+id,severity,code,message,id,List.of()));}
    private void addPair(List<Issue> out,String code,String message,UUID a,UUID b){out.add(new Issue(code+":"+a+":"+b,"WARNING",code,message,a,List.of(b)));}
}
