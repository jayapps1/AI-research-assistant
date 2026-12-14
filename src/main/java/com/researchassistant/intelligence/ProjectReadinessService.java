package com.researchassistant.intelligence;
import com.researchassistant.identity.entity.User;
import com.researchassistant.projectwork.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import java.time.OffsetDateTime;
import static com.researchassistant.intelligence.IntelligenceDtos.*;
import com.researchassistant.intelligence.IntelligenceDtos.Action;
import static com.researchassistant.projectwork.ProjectWorkDtos.*;

/** Metadata-only projection. Required atomic checks have equal weight, optional modules excluded. */
@Service
@Transactional(readOnly=true)
public class ProjectReadinessService {
 private final ProjectIntelligenceService projects;
 private final JdbcTemplate jdbc;
 public ProjectReadinessService(ProjectIntelligenceService projects,JdbcTemplate jdbc) {this.projects=projects;this.jdbc=jdbc;}
 public List<Run> runs(UUID project) {
  return jdbc.query("""
   select a.*, (select count(*) from analysis_results r where r.analysis_run_id=a.id) result_count,
   (select count(distinct f.id) from research_findings f join research_finding_analysis_results x on x.finding_id=f.id
    join analysis_results r on r.id=x.analysis_result_id where r.analysis_run_id=a.id and f.status='APPROVED') finding_count
   from analysis_runs a where a.project_id=? order by a.created_at,a.id
   """,(r,n)->new Run(r.getObject("id",UUID.class),r.getObject("objective_id",UUID.class),r.getObject("dataset_id",UUID.class),r.getString("title"),r.getString("analysis_type"),r.getString("status"),r.getString("parameters_json"),r.getObject("completed_at",OffsetDateTime.class),r.getInt("result_count"),r.getInt("finding_count")),project);
 }
 public static PlanStatus status(List<Run> runs,List<DatasetSummary> datasets) {
  if(runs.isEmpty())return PlanStatus.NOT_STARTED;
  if(runs.stream().anyMatch(r->r.status().equals("RUNNING")))return PlanStatus.RUNNING;
  if(runs.stream().anyMatch(r->r.status().equals("FAILED")))return PlanStatus.BLOCKED;
  if(runs.stream().allMatch(r->r.status().equals("COMPLETED")&&r.resultCount()>0))
   return runs.stream().allMatch(r->r.findingCount()>0)?PlanStatus.COMPLETE:PlanStatus.FINDING_REQUIRED;
  if(datasets.isEmpty()||datasets.stream().anyMatch(d->!d.status().equals("READY")||d.records()==0||d.variables()==0))return PlanStatus.VALIDATION_REQUIRED;
  return PlanStatus.READY_TO_RUN;
 }
 private AnalysisIntelligence analysis(Summary summary,List<Run> runs) {
  var project=summary.project().projectId();
  var objectives=summary.objectives().stream().map(o->{
   var linked=runs.stream().filter(r->o.id().equals(r.objectiveId())).toList();
   var datasets=summary.datasets().stream().filter(d->linked.stream().anyMatch(r->d.id().equals(r.datasetId()))).toList();
   return new ObjectiveAnalysis(o.id(),o.text(),status(linked,datasets),linked,datasets,"/app/projects/"+project+"/analysis?objectiveId="+o.id());
  }).toList();
  var capabilities=summary.workflow().modules().stream().flatMap(m->m.expectedAnalysisCapabilities()==null?java.util.stream.Stream.<String>empty():m.expectedAnalysisCapabilities().stream()).distinct().toList();
  return new AnalysisIntelligence(project,summary.workflowType(),objectives,summary.datasets(),capabilities,List.of("Analysis plans reuse existing project-owned runs. No statistical test is recommended without design metadata.","Qualitative coding, themes and memos are not available in this workspace."));
 }
 public AnalysisIntelligence analysis(UUID project,User user) {var s=projects.summary(project,user);return analysis(s,runs(project));}
 public Readiness readiness(UUID project,User user) {
  var s=projects.summary(project,user);var analysis=analysis(s,runs(project));
  var issues=new ArrayList<Issue>();var categories=new ArrayList<Category>();String base="/app/projects/"+project;
  for(var m:s.modules()) {
   // Analysis is calculated from actual objective-linked results below, rather than the legacy module notes gate.
   if(m.key().equals("ANALYSIS"))continue;
   var local=new ArrayList<Issue>();
   for(var check:m.checks())if(check.completed()<check.total()) {
    var issue=new Issue("WORKFLOW_"+check.key()+"_INCOMPLETE",Severity.HIGH,m.label()+": "+check.label(),
     check.completed()+" of "+check.total()+" required checks completed",null,null,m.key(),"Continue "+m.label(),base+"/research?module="+m.key(),false);
    local.add(issue);if(m.required())issues.add(issue);
   }
   categories.add(new Category(m.key(),m.label(),m.completionPercent(),m.required(),m.checks().stream().mapToInt(Check::total).sum(),m.checks().stream().mapToInt(Check::completed).sum(),m.missingRequirements(),local));
  }
  boolean analysisRequired=s.workflow().modules().stream().anyMatch(m->m.required()&&("ANALYSIS".equals(m.key())||(m.expectedAnalysisCapabilities()!=null&&!m.expectedAnalysisCapabilities().isEmpty())));
  int completed=0;var analysisIssues=new ArrayList<Issue>();
  for(var o:analysis.objectives()) {
   if(o.status()==PlanStatus.COMPLETE)completed++;
   else if(analysisRequired||!o.runs().isEmpty()) {
    String code=o.status()==PlanStatus.FINDING_REQUIRED?"OBJECTIVE_NO_FINDING":"ANALYSIS_NOT_COMPLETED";
    var i=new Issue(code,Severity.HIGH,o.objective(),o.status().name(),EntityType.OBJECTIVE,o.objectiveId(),"ANALYSIS",o.status()==PlanStatus.FINDING_REQUIRED?"Review results and approve a supported finding":"Link a validated dataset and complete analysis",o.targetRoute(),false);
    analysisIssues.add(i);issues.add(i);
   }
  }
  if(analysisRequired||analysis.objectives().stream().anyMatch(o->!o.runs().isEmpty()))categories.add(new Category("ANALYSIS","Objective analysis",percent(completed,Math.max(1,analysis.objectives().size())),analysisRequired,Math.max(1,analysis.objectives().size()),completed,analysisIssues.stream().map(Issue::recommendedAction).toList(),analysisIssues));
  for(var d:s.datasets())if(d.status().equals("INVALID")&&analysis.objectives().stream().flatMap(o->o.datasets().stream()).anyMatch(x->x.id().equals(d.id())))
   issues.add(new Issue("DATASET_VALIDATION_FAILED",Severity.BLOCKER,"Dataset validation failed",d.name(),EntityType.DATASET,d.id(),"ANALYSIS","Resolve validation errors",d.targetRoute(),true));
  for(var r:s.requirements())if(r.required()&&s.workRecords().stream().noneMatch(w->w.kind()==RecordKind.TEST_CASE&&r.id().equals(w.linkedRequirementId())))
   issues.add(new Issue("REQUIREMENT_NOT_TESTED",Severity.HIGH,"Requirement has no test",r.requirementCode()+" "+r.title(),EntityType.REQUIREMENT,r.id(),"TESTING","Link a test case",base+"/research?module=TESTING",false));
  for(var t:s.workRecords())if(t.kind()==RecordKind.TEST_CASE&&t.required()) {
   if(TestingPolicy.executed(t) && (t.status()==WorkStatus.FAILED || t.status()==WorkStatus.BLOCKED))issues.add(new Issue("TEST_OUTCOME_REVIEW",Severity.HIGH,"Executed test requires review",t.recordCode()+": "+t.status(),EntityType.TEST_CASE,t.id(),"TESTING","Review failed or blocked test "+t.recordCode(),base+"/research?module=TESTING",false));
   if(!TestingPolicy.executed(t))issues.add(new Issue("TEST_RESULT_MISSING",Severity.HIGH,"Test actual result missing",t.recordCode(),EntityType.TEST_CASE,t.id(),"TESTING","Record the actual test result",base+"/research?module=TESTING",false));
   if(s.modules().stream().anyMatch(m->m.key().equals("TESTING") && m.checks().stream().anyMatch(c->c.key().equals("TEST_EVIDENCE"))) && t.evidenceIds().stream().noneMatch(id->s.evidence().stream().anyMatch(e->e.id().equals(id)&&e.available()&&e.empirical())))issues.add(new Issue("TEST_EVIDENCE_MISSING",Severity.HIGH,"Test evidence missing",t.recordCode(),EntityType.TEST_CASE,t.id(),"TESTING","Attach empirical testing evidence",base+"/research?module=TESTING",false));
  }
  var sections=new ArrayList<SectionReadiness>();
  for(var section:s.reportSections()) {
   var related=s.modules().stream().filter(m->m.linkedReportSections().stream().anyMatch(x->x.sectionId().equals(section.sectionId()))&&!m.editor().equals("REPORT")).toList();
   boolean available=!related.isEmpty()&&related.stream().allMatch(m->m.checks().stream().allMatch(c->c.completed()>=c.total()));
   String state=section.savedContent()?"DRAFT_SAVED":available?"READY_TO_DRAFT":"NOT_READY";
   sections.add(new SectionReadiness(section.sectionId(),section.heading(),state,related.stream().flatMap(m->m.missingRequirements().stream()).toList(),section.targetRoute()));
   if(state.equals("READY_TO_DRAFT"))issues.add(new Issue("REPORT_SECTION_READY_TO_DRAFT",Severity.MEDIUM,section.heading()+" is ready to draft","Saved source prerequisites are available; report content is still missing.",EntityType.REPORT_SECTION,section.sectionId(),"REPORT","Draft report section",section.targetRoute(),false));
  }
  int required=s.reportCoverage().stream().mapToInt(ChapterCoverage::requiredSections).sum();int saved=s.reportCoverage().stream().mapToInt(ChapterCoverage::sectionsWithContent).sum();
  int templateRequired=(int)s.workflow().sectionRequirements().stream().filter(x->x.required()).count();
  required=Math.max(required,templateRequired);
  if(required>0) {
   var missing=new ArrayList<String>();
   if(saved<required) {missing.add(saved+" of "+required+" required report sections have meaningful saved content");issues.add(new Issue("REPORT_SECTION_EMPTY",Severity.HIGH,"Required report content missing",missing.getFirst(),EntityType.REPORT_SECTION,null,"REPORT","Continue report drafting",base+"/report",false));}
   categories.removeIf(c->c.key().equals("REPORT")||c.key().equals("DRAFT_WORK"));
   categories.add(new Category("REPORT","Report",percent(saved,required),true,required,saved,missing,List.of()));
  }
  boolean referencesRequired=s.workflow().sectionRequirements().stream().anyMatch(x->x.required()&&(x.semanticPurpose().name().equals("REFERENCES")||x.semanticPurpose().name().equals("LITERATURE_REVIEW")));
  if(referencesRequired) {
   var counts=jdbc.queryForMap("select count(*) total,count(*) filter(where r.metadata_status in ('COMPLETE','VERIFIED','RESOLVED') and p.available_for_citation) ready from project_references p join reference_entries r on r.id=p.reference_id where p.project_id=? and p.status='ACTIVE'",project);
   int total=((Number)counts.get("total")).intValue();int ready=((Number)counts.get("ready")).intValue();
   var missing=ready<Math.max(1,total)?List.of(ready+" of "+Math.max(1,total)+" active references have complete metadata and citation availability"):List.<String>of();
   categories.add(new Category("REFERENCES","References",percent(ready,Math.max(1,total)),true,Math.max(1,total),ready,missing,List.of()));
   if(!missing.isEmpty())issues.add(new Issue("REFERENCE_METADATA_INCOMPLETE",Severity.HIGH,"Reference metadata requires review",missing.getFirst(),null,null,"REFERENCES","Review references",base+"/references",false));
  }
  int blockers=(int)issues.stream().filter(Issue::blocking).count();
  // Some legitimate generic/legacy templates declare no mandatory sections.
  // A saved report is still required, but optional sections must not create an impossible gate.
  Integer overall=overall(categories);Integer report=required==0
   ?(s.reportId()==null?null:s.reportSections().stream()
     .filter(section->!Set.of("TITLE_PAGE","ABSTRACT","ACKNOWLEDGEMENTS","TABLE_OF_CONTENTS","LIST_OF_FIGURES","LIST_OF_TABLES","REFERENCES").contains(section.semanticPurpose()))
     .anyMatch(ReportDestination::savedContent)?100:0)
   :percent(saved,required);
  return new Readiness(project,overall,report,categories,issues,blockers,issues.size()-blockers,overall!=null&&overall==100&&report!=null&&report==100&&issues.stream().noneMatch(i->i.severity()==Severity.HIGH||i.blocking()),sections,actions(issues),"Equal weight per required atomic check; optional modules excluded. Report percentage counts required sections with meaningful saved content. Draft content is not evidence of project completion.");
 }
 public static Integer overall(List<Category> categories) {int total=categories.stream().filter(Category::required).mapToInt(Category::requiredItems).sum();int done=categories.stream().filter(Category::required).mapToInt(Category::completedItems).sum();return total==0?null:percent(done,total);}
 private static int percent(int done,int total) {return total==0?0:(int)Math.round(100.0*done/total);}
 public static List<Action> actions(List<Issue> issues) {
  return issues.stream().sorted(Comparator.comparing(Issue::severity).thenComparingInt(i->switch(i.code()){case "DATASET_VALIDATION_FAILED"->0;case "TEST_RESULT_MISSING"->1;case "TEST_EVIDENCE_MISSING"->2;case "REQUIREMENT_NOT_TESTED"->3;case "ANALYSIS_NOT_COMPLETED"->4;case "OBJECTIVE_NO_FINDING"->5;default->6;}).thenComparing(Issue::category).thenComparing(Issue::code).thenComparing(i->Objects.toString(i.entityId(),"")))
   .map(i->new Action(i.code()+":"+Objects.toString(i.entityId(),i.category()),i.code(),i.severity(),i.recommendedAction(),i.message(),i.category(),i.entityType(),i.entityId(),i.targetRoute(),"NAVIGATE")).distinct().limit(5).toList();
 }
}
