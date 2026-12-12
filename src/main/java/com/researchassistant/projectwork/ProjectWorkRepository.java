package com.researchassistant.projectwork;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.util.*;
import java.sql.*;
import java.time.OffsetDateTime;
import static com.researchassistant.projectwork.ProjectWorkDtos.*;

@Repository
public class ProjectWorkRepository {
    private final JdbcTemplate jdbc;
    public ProjectWorkRepository(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    private static List<UUID> ids(ResultSet rs,String column) throws SQLException {
        var array=rs.getArray(column); if(array==null) return List.of();
        return Arrays.stream((Object[])array.getArray()).map(v -> UUID.fromString(v.toString())).toList();
    }
    public List<Requirement> requirements(UUID project) {
        return jdbc.query("""
            select r.*,array(select objective_id from project_work_requirement_objectives where requirement_id=r.id order by objective_id) objective_ids
            from project_work_requirements r where project_id=? order by created_at,id
            """,(r,n)->new Requirement(r.getObject("id",UUID.class),project,r.getString("requirement_code"),RequirementType.valueOf(r.getString("type")),
                r.getString("title"),r.getString("description"),Priority.valueOf(r.getString("priority")),RequirementStatus.valueOf(r.getString("status")),
                r.getString("source"),r.getBoolean("required"),ids(r,"objective_ids"),r.getLong("version"),r.getObject("created_at",OffsetDateTime.class),r.getObject("updated_at",OffsetDateTime.class)),project);
    }
    public List<WorkRecord> records(UUID project) {
        return jdbc.query("""
            select r.*,array(select evidence_id from project_work_record_evidence where record_id=r.id order by evidence_id) evidence_ids
            from project_work_records r where project_id=? order by created_at,id
            """,(r,n)->new WorkRecord(r.getObject("id",UUID.class),project,r.getString("record_code"),RecordKind.valueOf(r.getString("kind")),
                r.getString("title"),r.getString("description"),WorkStatus.valueOf(r.getString("status")),r.getBoolean("required"),r.getString("technology"),
                r.getString("implementation_notes"),r.getString("test_type")==null?null:TestType.valueOf(r.getString("test_type")),r.getString("expected_result"),
                r.getString("actual_result"),r.getObject("linked_requirement_id",UUID.class),r.getObject("linked_objective_id",UUID.class),
                r.getObject("linked_report_section_id",UUID.class),ids(r,"evidence_ids"),r.getLong("version"),r.getObject("created_at",OffsetDateTime.class),r.getObject("updated_at",OffsetDateTime.class)),project);
    }
    public String allocate(UUID project,String prefix) {
        Long next=jdbc.queryForObject("""
            insert into project_work_counters(id,project_id,kind,next_number) values(?,?,?,1)
            on conflict(project_id,kind) do update set next_number=project_work_counters.next_number+1 returning next_number
            """,Long.class,UUID.randomUUID(),project,prefix);
        return prefix+"-"+String.format(Locale.ROOT,"%03d",next);
    }
    public void createRequirement(UUID id,UUID project,String code,RequirementInput input,UUID actor) {
        jdbc.update("""
            insert into project_work_requirements(id,project_id,requirement_code,type,title,description,priority,status,source,required,created_by)
            values(?,?,?,?,?,?,?,?,?,?,?)
            """,id,project,code,input.type().name(),input.title().trim(),input.description(),input.priority().name(),input.status().name(),input.source(),input.required(),actor);
        objectiveLinks(id,input.linkedObjectiveIds());
    }
    public int updateRequirement(UUID project,UUID id,RequirementInput input) {
        int changed=jdbc.update("""
            update project_work_requirements set title=?,description=?,priority=?,status=?,source=?,required=?,version=version+1,updated_at=now()
            where project_id=? and id=? and version=?
            """,input.title().trim(),input.description(),input.priority().name(),input.status().name(),input.source(),input.required(),project,id,input.expectedVersion());
        if(changed==1) { jdbc.update("delete from project_work_requirement_objectives where requirement_id=?",id); objectiveLinks(id,input.linkedObjectiveIds()); }
        return changed;
    }
    private void objectiveLinks(UUID id,List<UUID> objectives) {
        for(var objective:objectives==null?List.<UUID>of():objectives.stream().distinct().toList())
            jdbc.update("insert into project_work_requirement_objectives(requirement_id,objective_id) values(?,?)",id,objective);
    }
    public void createRecord(UUID id,UUID project,String code,WorkInput input,UUID actor) {
        jdbc.update("""
            insert into project_work_records(id,project_id,record_code,kind,title,description,status,required,technology,implementation_notes,
              test_type,expected_result,actual_result,linked_requirement_id,linked_objective_id,linked_report_section_id,created_by)
            values(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
            """,id,project,code,input.kind().name(),input.title().trim(),input.description(),input.status().name(),input.required(),input.technology(),input.implementationNotes(),
            input.testType()==null?null:input.testType().name(),input.expectedResult(),input.actualResult(),input.linkedRequirementId(),input.linkedObjectiveId(),input.linkedReportSectionId(),actor);
        evidenceLinks(id,input.evidenceIds());
    }
    public int updateRecord(UUID project,UUID id,WorkInput input) {
        int changed=jdbc.update("""
            update project_work_records set title=?,description=?,status=?,required=?,technology=?,implementation_notes=?,test_type=?,expected_result=?,
            actual_result=?,linked_requirement_id=?,linked_objective_id=?,linked_report_section_id=?,version=version+1,updated_at=now()
            where project_id=? and id=? and version=?
            """,input.title().trim(),input.description(),input.status().name(),input.required(),input.technology(),input.implementationNotes(),input.testType()==null?null:input.testType().name(),
            input.expectedResult(),input.actualResult(),input.linkedRequirementId(),input.linkedObjectiveId(),input.linkedReportSectionId(),project,id,input.expectedVersion());
        if(changed==1) {jdbc.update("delete from project_work_record_evidence where record_id=?",id); evidenceLinks(id,input.evidenceIds());}
        return changed;
    }
    private void evidenceLinks(UUID id,List<UUID> evidence) {
        for(var item:evidence==null?List.<UUID>of():evidence.stream().distinct().toList())
            jdbc.update("insert into project_work_record_evidence(record_id,evidence_id) values(?,?)",id,item);
    }
    public boolean owns(String table,UUID project,Collection<UUID> ids) {
        if(ids==null||ids.isEmpty())return true;
        if(!Set.of("research_objectives","project_evidence","project_work_requirements").contains(table))throw new IllegalArgumentException("Unsupported ownership table");
        var unique=new LinkedHashSet<>(ids);var args=new ArrayList<Object>();args.add(project);args.addAll(unique);
        Long count=jdbc.queryForObject("select count(*) from "+table+" where project_id=? and id in ("+String.join(",",Collections.nCopies(unique.size(),"?"))+")",Long.class,args.toArray());
        return count!=null&&count==unique.size();
    }
    public boolean ownsSection(UUID project,UUID id) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
            select exists(select 1 from research_report_sections s join research_report_chapters c on c.id=s.chapter_id
            join research_reports r on r.id=c.report_id where r.project_id=? and s.id=?)
            """,Boolean.class,project,id));
    }
}
