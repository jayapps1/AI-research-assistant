package com.researchassistant.intelligence;
import com.researchassistant.identity.entity.User;
import com.researchassistant.project.service.ProjectAuthorizationService;
import com.researchassistant.projectwork.*;
import com.researchassistant.common.error.CodedApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static com.researchassistant.intelligence.IntelligenceDtos.*;
import static com.researchassistant.projectwork.ProjectWorkDtos.RecordKind;
@Service
@Transactional(readOnly=true)
public class ProjectTraceabilityService {
 @org.springframework.beans.factory.annotation.Autowired private com.researchassistant.security.audit.SecurityAuditService audit;
 private final ProjectAuthorizationService auth;private final ProjectIntelligenceService projects;private final JdbcTemplate jdbc;
 public ProjectTraceabilityService(ProjectAuthorizationService auth,ProjectIntelligenceService projects,JdbcTemplate jdbc) {this.auth=auth;this.projects=projects;this.jdbc=jdbc;}
 public static boolean supported(EntityType source,Relation relation,EntityType target) {
  return switch(relation) {
   case ADDRESSED_BY -> source==EntityType.OBJECTIVE&&Set.of(EntityType.QUESTION,EntityType.REQUIREMENT,EntityType.FINDING,EntityType.CONCLUSION).contains(target);
   case IMPLEMENTED_BY -> source==EntityType.REQUIREMENT&&target==EntityType.IMPLEMENTATION;
   case VERIFIED_BY -> source==EntityType.REQUIREMENT&&target==EntityType.TEST_CASE;
   case ANALYZED_BY -> source==EntityType.OBJECTIVE&&target==EntityType.ANALYSIS_RUN;
   case SUPPORTED_BY -> (source==EntityType.ANALYSIS_RUN&&target==EntityType.DATASET)||Set.of(EntityType.TEST_CASE,EntityType.IMPLEMENTATION,EntityType.FINDING).contains(source)&&target==EntityType.EVIDENCE;
   case SUPPORTS -> (source==EntityType.ANALYSIS_RUN&&target==EntityType.FINDING)||(source==EntityType.TEST_CASE&&target==EntityType.FINDING)||(source==EntityType.FINDING&&Set.of(EntityType.DISCUSSION,EntityType.CONCLUSION,EntityType.RECOMMENDATION).contains(target))||(source==EntityType.CONCLUSION&&target==EntityType.RECOMMENDATION);
   case USED_IN -> source!=EntityType.REPORT_SECTION&&target==EntityType.REPORT_SECTION;
  };
 }
 private boolean owns(UUID project,EntityType type,UUID id) {
  String table=switch(type){case OBJECTIVE->"research_objectives";case QUESTION->"research_questions";case HYPOTHESIS->"research_hypotheses";case REQUIREMENT->"project_work_requirements";case IMPLEMENTATION,TEST_CASE->"project_work_records";case DATASET->"research_datasets";case ANALYSIS_RUN->"analysis_runs";case FINDING->"research_findings";case DISCUSSION->"finding_discussions";case CONCLUSION->"research_conclusions";case RECOMMENDATION->"research_recommendations";case EVIDENCE->"project_evidence";case REPORT_SECTION->null;};
  if(table==null)return Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from research_report_sections s join research_report_chapters c on c.id=s.chapter_id join research_reports r on r.id=c.report_id where r.project_id=? and s.id=?)",Boolean.class,project,id));
  String kind=type==EntityType.IMPLEMENTATION?" and kind='IMPLEMENTATION'":type==EntityType.TEST_CASE?" and kind='TEST_CASE'":"";
  return Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from "+table+" where project_id=? and id=?"+kind+")",Boolean.class,project,id));
 }
 @Transactional public Link create(UUID project,User user,LinkInput input) {
  auth.requireProjectEditor(project,user);
  if(!supported(input.sourceType(),input.relationshipType(),input.targetType()))throw new CodedApiException(HttpStatus.BAD_REQUEST,"TRACEABILITY_LINK_INVALID","This relationship is not supported.");
  if(!owns(project,input.sourceType(),input.sourceId())||!owns(project,input.targetType(),input.targetId()))throw new CodedApiException(HttpStatus.BAD_REQUEST,"TRACEABILITY_CROSS_PROJECT","Both endpoints must exist in this project.");
  UUID id=UUID.randomUUID();
  jdbc.update("insert into project_traceability_links(id,project_id,source_type,source_id,target_type,target_id,relationship_type,created_by) values(?,?,?,?,?,?,?,?) on conflict(project_id,source_type,source_id,target_type,target_id,relationship_type) do nothing",id,project,input.sourceType().name(),input.sourceId(),input.targetType().name(),input.targetId(),input.relationshipType().name(),user.getId());
  audit.record(user.getId(),com.researchassistant.security.audit.SecurityAuditEventType.TRACEABILITY_LINK_CREATED);
  return jdbc.queryForObject("select id from project_traceability_links where project_id=? and source_type=? and source_id=? and target_type=? and target_id=? and relationship_type=?",(r,n)->new Link(r.getObject(1,UUID.class),input.sourceType(),input.sourceId(),input.targetType(),input.targetId(),input.relationshipType()),project,input.sourceType().name(),input.sourceId(),input.targetType().name(),input.targetId(),input.relationshipType().name());
 }
 @Transactional public void delete(UUID project,UUID id,User user) {
  auth.requireProjectEditor(project,user);
  if(jdbc.update("delete from project_traceability_links where project_id=? and id=?",project,id)==0)
   throw new com.researchassistant.common.exception.ResourceNotFoundException("Traceability link not found in this project.");
  audit.record(user.getId(),com.researchassistant.security.audit.SecurityAuditEventType.TRACEABILITY_LINK_DELETED);
 }
 private static void edge(List<Link> links,EntityType s,UUID sid,EntityType t,UUID tid,Relation rel) {if(sid!=null&&tid!=null)links.add(new Link(null,s,sid,t,tid,rel));}
 public Traceability view(UUID project,User user) {
  var s=projects.summary(project,user);var nodes=new LinkedHashMap<UUID,Node>();var links=new ArrayList<Link>();
  for(var o:s.objectives())nodes.put(o.id(),new Node(EntityType.OBJECTIVE,o.id(),o.text(),null));
  for(var r:s.requirements()) {nodes.put(r.id(),new Node(EntityType.REQUIREMENT,r.id(),r.requirementCode()+" "+r.title(),r.status().name()));for(var o:r.linkedObjectiveIds())edge(links,EntityType.OBJECTIVE,o,EntityType.REQUIREMENT,r.id(),Relation.ADDRESSED_BY);}
  for(var w:s.workRecords()) {var type=w.kind()==RecordKind.TEST_CASE?EntityType.TEST_CASE:EntityType.IMPLEMENTATION;nodes.put(w.id(),new Node(type,w.id(),w.recordCode()+" "+w.title(),w.status().name()));edge(links,EntityType.REQUIREMENT,w.linkedRequirementId(),type,w.id(),type==EntityType.TEST_CASE?Relation.VERIFIED_BY:Relation.IMPLEMENTED_BY);for(var e:w.evidenceIds())edge(links,type,w.id(),EntityType.EVIDENCE,e,Relation.SUPPORTED_BY);edge(links,type,w.id(),EntityType.REPORT_SECTION,w.linkedReportSectionId(),Relation.USED_IN);}
  for(var e:s.evidence()) {nodes.put(e.id(),new Node(EntityType.EVIDENCE,e.id(),Objects.toString(e.caption(),e.type()),e.available()?"AVAILABLE":"UNAVAILABLE"));edge(links,EntityType.EVIDENCE,e.id(),EntityType.REPORT_SECTION,e.sectionId(),Relation.USED_IN);}
  for(var section:s.reportSections())nodes.put(section.sectionId(),new Node(EntityType.REPORT_SECTION,section.sectionId(),section.heading(),section.savedContent()?"DRAFT_SAVED":"EMPTY"));
  jdbc.query("select id,text,objective_id from research_questions where project_id=?",r->{UUID id=r.getObject(1,UUID.class);nodes.put(id,new Node(EntityType.QUESTION,id,r.getString(2),null));edge(links,EntityType.OBJECTIVE,r.getObject(3,UUID.class),EntityType.QUESTION,id,Relation.ADDRESSED_BY);},project);
  jdbc.query("select id,title,status,objective_id,dataset_id from analysis_runs where project_id=?",r->{UUID id=r.getObject(1,UUID.class);nodes.put(id,new Node(EntityType.ANALYSIS_RUN,id,r.getString(2),r.getString(3)));edge(links,EntityType.OBJECTIVE,r.getObject(4,UUID.class),EntityType.ANALYSIS_RUN,id,Relation.ANALYZED_BY);edge(links,EntityType.ANALYSIS_RUN,id,EntityType.DATASET,r.getObject(5,UUID.class),Relation.SUPPORTED_BY);},project);
  for(var d:s.datasets())nodes.put(d.id(),new Node(EntityType.DATASET,d.id(),d.name(),d.status()));
  for(var spec:List.of(new String[]{"research_findings","FINDING"},new String[]{"research_conclusions","CONCLUSION"},new String[]{"research_recommendations","RECOMMENDATION"}))
   jdbc.query("select id,title,status from "+spec[0]+" where project_id=?",r->{UUID id=r.getObject(1,UUID.class);nodes.put(id,new Node(EntityType.valueOf(spec[1]),id,r.getString(2),r.getString(3)));},project);
  jdbc.query("select r.analysis_run_id,x.finding_id from research_finding_analysis_results x join analysis_results r on r.id=x.analysis_result_id where r.project_id=?",r->{edge(links,EntityType.ANALYSIS_RUN,r.getObject(1,UUID.class),EntityType.FINDING,r.getObject(2,UUID.class),Relation.SUPPORTS);},project);
  for(var spec:List.of(new String[]{"research_conclusion_findings","finding_id","conclusion_id","FINDING","CONCLUSION","research_conclusions"},new String[]{"research_recommendation_findings","finding_id","recommendation_id","FINDING","RECOMMENDATION","research_recommendations"},new String[]{"research_recommendation_conclusions","conclusion_id","recommendation_id","CONCLUSION","RECOMMENDATION","research_recommendations"}))
   jdbc.query("select x."+spec[1]+",x."+spec[2]+" from "+spec[0]+" x join "+spec[5]+" t on t.id=x."+spec[2]+" where t.project_id=?",r->{edge(links,EntityType.valueOf(spec[3]),r.getObject(1,UUID.class),EntityType.valueOf(spec[4]),r.getObject(2,UUID.class),Relation.SUPPORTS);},project);
  for(var spec:List.of(new String[]{"research_findings","FINDING"},new String[]{"research_conclusions","CONCLUSION"}))
   jdbc.query("select id,objective_id from "+spec[0]+" where project_id=?",r->{edge(links,EntityType.OBJECTIVE,r.getObject(2,UUID.class),EntityType.valueOf(spec[1]),r.getObject(1,UUID.class),Relation.ADDRESSED_BY);},project);
  jdbc.query("select id,finding_id,interpretation from finding_discussions where project_id=?",r->{UUID id=r.getObject(1,UUID.class);nodes.put(id,new Node(EntityType.DISCUSSION,id,r.getString(3),null));edge(links,EntityType.FINDING,r.getObject(2,UUID.class),EntityType.DISCUSSION,id,Relation.SUPPORTS);},project);
  links.addAll(jdbc.query("select * from project_traceability_links where project_id=? order by created_at,id",(r,n)->new Link(r.getObject("id",UUID.class),EntityType.valueOf(r.getString("source_type")),r.getObject("source_id",UUID.class),EntityType.valueOf(r.getString("target_type")),r.getObject("target_id",UUID.class),Relation.valueOf(r.getString("relationship_type"))),project));
  links.removeIf(l->!nodes.containsKey(l.sourceId())||!nodes.containsKey(l.targetId()));
  var rows=new ArrayList<TraceRow>();var used=new HashSet<UUID>();
  for(var o:s.objectives()) {
   var reached=new LinkedHashSet<UUID>();reached.add(o.id());boolean changed;
   do {changed=false;for(var l:links)if(reached.contains(l.sourceId())&&reached.add(l.targetId()))changed=true;}while(changed);
   used.addAll(reached);var related=reached.stream().filter(id->!id.equals(o.id())).map(nodes::get).filter(Objects::nonNull).toList();var warnings=new ArrayList<String>();
   if(related.stream().noneMatch(n->n.type()==EntityType.FINDING))warnings.add("Objective has no linked finding.");
   if(related.stream().noneMatch(n->n.type()==EntityType.CONCLUSION))warnings.add("Conclusion does not yet address this objective.");
   if(related.stream().noneMatch(n->n.type()==EntityType.REPORT_SECTION))warnings.add("No report section is linked.");
   for(var t:s.workRecords())if(reached.contains(t.id())&&t.kind()==RecordKind.TEST_CASE) {
    if(t.actualResult()==null||t.actualResult().isBlank())warnings.add(t.recordCode()+" has no actual result.");
    if(t.evidenceIds().isEmpty())warnings.add(t.recordCode()+" has no evidence.");
   }
   rows.add(new TraceRow(o.id(),o.text(),related,warnings));
  }
  return new Traceability(project,rows,List.copyOf(links),nodes.values().stream().filter(n->!used.contains(n.id())).toList());
 }
}
