package com.researchassistant.academic.context;

import com.researchassistant.identity.entity.User;
import com.researchassistant.project.service.ProjectAuthorizationService;
import com.researchassistant.project.entity.ResearchProjectStatus;
import com.researchassistant.security.audit.*;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.util.*;

/** Explicit editor approval is the sole transition from a suggestion to an approved decision. */
@Service
public class ProjectDecisionService {
 public record Request(@NotBlank @Size(max=120) String label,@NotBlank @Size(max=5000) String value,@NotNull Origin origin) {}
 public enum Origin {USER_APPROVED,AI_PROPOSED,SOURCE_DERIVED,TEMPLATE_REQUIRED}
 public record Decision(UUID id,String label,String value,String origin,String status,UUID approvedBy) {}
 private final JdbcTemplate jdbc;private final ProjectAuthorizationService auth;private final SecurityAuditService audit;
 @org.springframework.beans.factory.annotation.Autowired private com.researchassistant.audit.AuditEventService durableAudit;
 public ProjectDecisionService(JdbcTemplate jdbc,ProjectAuthorizationService auth,SecurityAuditService audit){this.jdbc=jdbc;this.auth=auth;this.audit=audit;}
 private void authorize(UUID project,User user,boolean edit){var c=edit?auth.requireProjectEditor(project,user):auth.requireProjectViewer(project,user);if(c.project().getStatus()==ResearchProjectStatus.TRASHED)throw new ResponseStatusException(HttpStatus.CONFLICT,"Restore the project before reviewing decisions.");}
 @Transactional(readOnly=true) public List<Decision> list(UUID project,User user){authorize(project,user,false);return forProject(project);}
 public List<Decision> forProject(UUID project){return jdbc.query("select id,label,value,origin,status,approved_by from academic_project_decisions where project_id=? order by created_at,id",(r,n)->new Decision(r.getObject(1,UUID.class),r.getString(2),r.getString(3),r.getString(4),r.getString(5),r.getObject(6,UUID.class)),project);}
 @Transactional public Decision create(UUID project,User user,Request request){authorize(project,user,true);lock(project);String label=request.label().trim(),value=request.value().trim(),key=key(label);if(key.isEmpty())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Use a meaningful decision title.");UUID id=UUID.randomUUID();
  jdbc.update("insert into academic_project_decisions(id,project_id,decision_key,label,value,origin,status,created_by) values(?,?,?,?,?,?,'PROPOSED',?)",id,project,key,label,value,request.origin().name(),user.getId());
  if(request.origin()==Origin.USER_APPROVED)approveOwned(project,id,user);audit.record(user.getId(),SecurityAuditEventType.RESEARCH_PROJECT_UPDATED);record(project,id,user,com.researchassistant.audit.AuditEventType.PROJECT_DECISION_CREATED);return forProject(project).stream().filter(d->d.id().equals(id)).findFirst().orElseThrow();}
 @Transactional public Decision review(UUID project,UUID id,User user,boolean approve){authorize(project,user,true);lock(project);var decision=forProject(project).stream().filter(d->d.id().equals(id)).findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Decision not found in this project."));
  if(approve)approveOwned(project,id,user);else jdbc.update("update academic_project_decisions set status='REJECTED' where id=? and project_id=?",id,project);
  audit.record(user.getId(),SecurityAuditEventType.RESEARCH_PROJECT_UPDATED);record(project,id,user,com.researchassistant.audit.AuditEventType.PROJECT_DECISION_REVIEWED);return forProject(project).stream().filter(d->d.id().equals(id)).findFirst().orElseThrow();}
 private void record(UUID project,UUID id,User user,com.researchassistant.audit.AuditEventType type){if(durableAudit!=null){var p=auth.requireProjectEditor(project,user).project();var d=forProject(project).stream().filter(v->v.id().equals(id)).findFirst().orElseThrow();durableAudit.record(user.getId(),"USER",p.getWorkspace(),p,type,"ProjectDecision",id,"{\"decisionId\":\""+id+"\",\"status\":\""+d.status()+"\",\"origin\":\""+d.origin()+"\"}");}}
 private void approveOwned(UUID project,UUID id,User user){jdbc.update("update academic_project_decisions set status='SUPERSEDED' where project_id=? and status='APPROVED' and id<>? and decision_key=(select decision_key from academic_project_decisions where id=? and project_id=?)",project,id,id,project);jdbc.update("update academic_project_decisions set status='APPROVED',approved_by=?,approved_at=now() where id=? and project_id=?",user.getId(),id,project);}
 private void lock(UUID project){jdbc.queryForObject("select id from research_projects where id=? for update",UUID.class,project);}
 public static String key(String label){return Objects.toString(label,"").toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]","");}
}
