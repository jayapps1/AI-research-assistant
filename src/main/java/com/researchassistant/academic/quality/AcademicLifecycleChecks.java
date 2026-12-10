package com.researchassistant.academic.quality;

import com.researchassistant.academic.context.*;
import com.researchassistant.analysis.entity.SectionSemanticPurpose;
import com.researchassistant.analysis.service.AcademicDocumentPolicy;
import com.researchassistant.project.entity.AcademicWorkspaceType;
import org.springframework.stereotype.Component;
import java.util.*;

/** Shared lifecycle checks. Missing information stays unknown; suggestions never fill required facts. */
@Component
public class AcademicLifecycleChecks {
 public record Completeness(UUID sectionId,String kind,String status,List<String> missingItems) {}
 private final AcademicTextSimilarity similarity;
 public AcademicLifecycleChecks(AcademicTextSimilarity similarity){this.similarity=similarity;}
 public Map<String,String> facts(AcademicProjectContext c){var facts=new LinkedHashMap<String,String>();
  if(c.title()!=null)facts.put("Project Title",c.title());
  if(c.brief()!=null){for(var d:c.brief().customDetails())if(!d.values().isEmpty())facts.put(d.label(),String.join("; ",d.values()));if(c.brief().projectContext()!=null)facts.put("Project Location",c.brief().projectContext());}
  if(c.brief()!=null&&!c.brief().targetUsers().isEmpty())facts.put("Target Users",String.join("; ",c.brief().targetUsers()));
  c.decisions().stream().filter(d->d.status().equals("APPROVED")).forEach(d->facts.put(d.label(),d.value()));
  if(c.methodology()!=null&&!c.methodology().isBlank())facts.put("Recorded details",c.methodology());return facts;}
 public List<Completeness> completeness(AcademicProjectContext c,List<AcademicQualityEngine.Section> sections){var out=new ArrayList<Completeness>();String kind=AcademicTypePolicies.resolve(c.workspaceType(),c.projectType()).name();String facts=String.join("; ",facts(c).entrySet().stream().map(e->e.getKey()+": "+e.getValue()).toList()).toLowerCase(Locale.ROOT);
  for(var s:sections){String text=Objects.toString(s.text(),"");
   if(s.heading().matches("(?is).*(?:timeline|schedule).*")){var missing=new ArrayList<String>();if(!text.matches("(?is).*(?:\\d+\\s*(?:[-–]\\s*\\d+\\s*)?(?:days?|weeks?|months?|years?)|(?:days?|weeks?|months?)\\s*\\d+|\\d{4}-\\d{2}-\\d{2}|\\d{1,2}/\\d{1,2}/\\d{4}|(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\s+(?:\\d{1,2},?\\s+)?\\d{4}).*"))missing.add("Dates, durations or numbered weeks/months for the planned activities");
    if(missing.isEmpty()&&s.generated()&&c.approvedContent().stream().noneMatch(a->a.id().equals(s.id()))&&facts(c).keySet().stream().noneMatch(k->k.matches("(?i).*(?:schedule|timeline|duration|milestone|start date|end date|period).*")))missing.add("User approval for the proposed dates/durations; an AI sprint sequence is not an approved schedule");
    out.add(new Completeness(s.id(),"TIMELINE",missing.isEmpty()?"COMPLETE":text.isBlank()?"NEEDS_PROJECT_INPUT":"PARTIAL",missing));}
   if(!Set.of(SectionSemanticPurpose.METHODOLOGY,SectionSemanticPurpose.POPULATION_SAMPLING,SectionSemanticPurpose.DATA_COLLECTION_METHOD,SectionSemanticPurpose.RESEARCH_INSTRUMENT).contains(s.purpose()))continue;
   var required=new LinkedHashMap<String,String>();
   boolean empirical=kind.equals("RESEARCH")||s.purpose()==SectionSemanticPurpose.POPULATION_SAMPLING||facts.matches("(?s).*\\b(?:survey|interview|questionnaire|sampling)\\b.*");
   if(c.workspaceType()!=AcademicWorkspaceType.COURSEWORK){
    required.put(kind.equals("SOFTWARE")?"Development methodology":"Project/research method or approach","method|design|approach");
    if(empirical){required.put("Study population / participants","population|participants");required.put("Sampling method","sampling|census");required.put("Sample size or explicit census rationale","sample size|sample_size|census");required.put("Data collection method","data collection|datacollection");required.put("Instrument / data source","instrument|data source");required.put("Analysis method","analysis method|analysis software|analysismethod");}
    else if(kind.equals("ENGINEERING")){required.put("Materials / components","material|component");required.put("Design criteria / standards","criteria|standard|constraint");required.put("Performance evaluation / testing method","evaluation|testing|performance");}
    else if(kind.equals("SOFTWARE")){required.put("Requirements gathering approach","requirements|elicitation");required.put("Testing / evaluation approach","testing|evaluation");}
    else if(kind.equals("BUSINESS")){required.put("Target market / customers","market|customer");required.put("Evaluation criteria","evaluation|criteria");}
   }
   // Coursework only acquires a requirement when its actual template node explicitly calls for it.
   if(s.purpose()==SectionSemanticPurpose.POPULATION_SAMPLING){required.put("Study population / participants","population|participants");required.put("Sampling method","sampling|census");}
   if(s.purpose()==SectionSemanticPurpose.DATA_COLLECTION_METHOD)required.put("Data collection method","data collection|datacollection");
   if(s.purpose()==SectionSemanticPurpose.RESEARCH_INSTRUMENT)required.put("Instrument / data source","instrument|data source");
   if(required.isEmpty())continue;var missing=required.entrySet().stream().filter(e->!facts.matches("(?s).*(?:"+e.getValue()+").*")).map(Map.Entry::getKey).toList();
   out.add(new Completeness(s.id(),"METHODOLOGY",missing.isEmpty()?"COMPLETE":missing.size()==required.size()?"NEEDS_PROJECT_INPUT":"PARTIAL",missing));
  }return List.copyOf(out);}
 public List<AcademicQualityEngine.Issue> assess(AcademicProjectContext c,List<AcademicQualityEngine.Section> sections){var out=new ArrayList<AcademicQualityEngine.Issue>();
  if(c.brief()!=null)for(var d:c.decisions())if(d.status().equals("APPROVED"))for(var b:c.brief().customDetails())if(ProjectDecisionService.key(d.label()).equals(ProjectDecisionService.key(b.label()))&&!b.values().isEmpty()&&!b.values().contains(d.value()))add(out,"PROJECT_DECISION_CONFLICT","The approved decision '"+d.label()+"' differs from Project Brief. Review both values; neither record was rewritten.",c.projectId());
  for(var item:completeness(c,sections))if(!item.missingItems().isEmpty())add(out,item.kind().equals("TIMELINE")?"TIMELINE_SCHEDULE_INCOMPLETE":"METHODOLOGY_NEEDS_PROJECT_INPUT","Missing approved information: "+String.join("; ",item.missingItems())+". Supply project details or review suggestions; no values were invented.",item.sectionId());
  if(!blank(c.problem())&&!blank(c.aim())&&similarity.concepts(c.problem()).size()>=4&&similarity.alignment(c.problem(),c.aim())<.12)add(out,"PROBLEM_AIM_ALIGNMENT","The aim has little clear connection to the recorded problem. Review their intended relationship.",c.projectId());
  String methods=sections.stream().filter(s->Set.of(SectionSemanticPurpose.METHODOLOGY,SectionSemanticPurpose.DATA_COLLECTION_METHOD,SectionSemanticPurpose.SYSTEM_DESIGN).contains(s.purpose())).map(s->Objects.toString(s.text(),"")).collect(java.util.stream.Collectors.joining(" "));
  String results=sections.stream().filter(s->Set.of(SectionSemanticPurpose.FINDINGS,SectionSemanticPurpose.TESTING).contains(s.purpose())).map(s->Objects.toString(s.text(),"")).collect(java.util.stream.Collectors.joining(" "));
  for(var objective:c.objectives()){if(similarity.concepts(methods).size()>=8&&similarity.alignment(objective.text(),methods)<.15)add(out,"OBJECTIVE_METHODOLOGY_ALIGNMENT","Review how methodology/design addresses this objective: "+objective.text(),objective.id());if(!AcademicDocumentPolicy.proposal(c.documentType())&&similarity.concepts(results).size()>=8&&similarity.alignment(objective.text(),results)<.15)add(out,"RESULT_OBJECTIVE_ALIGNMENT","Review which actual result evaluates this objective: "+objective.text(),objective.id());}
  var facts=facts(c);
  for(var s:sections){String body=Objects.toString(s.text(),"");if(body.isBlank())continue;
   if(s.generated()&&c.approvedContent().stream().noneMatch(a->a.id().equals(s.id()))&&Set.of(SectionSemanticPurpose.METHODOLOGY,SectionSemanticPurpose.POPULATION_SAMPLING).contains(s.purpose())){var sizes=java.util.regex.Pattern.compile("(?i)\\bsample(?:\\s+size)?\\s*(?:of|is|will be|:|=)?\\s*(\\d+)\\b").matcher(body);while(sizes.find())if(!String.join(" ",facts.values()).matches("(?s).*\\b"+sizes.group(1)+"\\b.*")&&!body.matches("(?is).*\\b(?:suggest|possible|recommend|according to|et al\\.)\\b.*"))out.add(new AcademicQualityEngine.Issue("UNAPPROVED_SAMPLE_SIZE:"+s.id(),"ERROR","UNAPPROVED_SAMPLE_SIZE","A sample size has not been supplied/approved as project context. Record the chosen size or clearly label it as a suggestion; no size was invented by validation.",s.id(),List.of()));}
   if(!AcademicDocumentPolicy.proposal(c.documentType())&&c.workspaceType()!=AcademicWorkspaceType.COURSEWORK&&Set.of(SectionSemanticPurpose.DISCUSSION,SectionSemanticPurpose.CONCLUSIONS).contains(s.purpose())&&!c.evidence().resultsAvailable()&&c.evidence().testRecords()==0&&c.evidence().implementationRecords()==0)add(out,"DISCUSSION_CONCLUSION_RESULT_SUPPORT","This section requires actual project findings/output; literature and planned decisions alone cannot establish completion.",s.id());
   if(!AcademicDocumentPolicy.proposal(c.documentType())&&Set.of(SectionSemanticPurpose.IMPLEMENTATION,SectionSemanticPurpose.TESTING,SectionSemanticPurpose.FINDINGS).contains(s.purpose())&&!AcademicDocumentPolicy.completionClaims(body).isEmpty()){var actual=s.purpose()==SectionSemanticPurpose.IMPLEMENTATION?c.evidence().implementation():s.purpose()==SectionSemanticPurpose.TESTING?c.evidence().tests():c.evidence().results();if(!actual.isEmpty()&&similarity.alignment(body,String.join(" ",actual))<.2)add(out,"EXECUTION_EVIDENCE_ALIGNMENT","The completion claim is not clearly connected to the supplied implementation/test/result records. Review its specific evidence; a record elsewhere in the project is insufficient.",s.id());}
   for(var fact:facts.entrySet()){String label=java.util.regex.Pattern.quote(fact.getKey());var explicit=java.util.regex.Pattern.compile("(?im)(?:^|[.;]\\s*)(?:the\\s+)?"+label+"\\s*(?:is|will be|:|=)\\s*([^.;\\n]+)").matcher(body);while(explicit.find())if(!explicit.group(1).toLowerCase(Locale.ROOT).contains(fact.getValue().toLowerCase(Locale.ROOT))&&similarity.score(explicit.group(1),fact.getValue())<.8)add(out,"APPROVED_PROJECT_FACT_CONFLICT","The section's '"+fact.getKey()+"' differs from the saved project value '"+fact.getValue()+"'. Review the discrepancy; approved facts were preserved.",s.id());}
   if(s.purpose()==SectionSemanticPurpose.SYSTEM_REQUIREMENTS&&c.brief()!=null&&!blank(c.brief().scope())&&similarity.concepts(body).size()>8&&similarity.alignment(c.brief().scope(),body)<.12)add(out,"SCOPE_REQUIREMENTS_ALIGNMENT","Review how these requirements stay within the approved project scope.",s.id());
  }return out;}
 private boolean blank(String v){return v==null||v.isBlank();}
 private void add(List<AcademicQualityEngine.Issue> out,String code,String message,UUID id){out.add(new AcademicQualityEngine.Issue(code+":"+id,"WARNING",code,message,id,List.of()));}
}
