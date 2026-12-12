package com.researchassistant.academic.context;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.analysis.entity.*;
import com.researchassistant.analysis.repository.*;
import com.researchassistant.analysis.service.AcademicDocumentPolicy;
import com.researchassistant.identity.entity.User;
import com.researchassistant.methodology.repository.MethodologyRepository;
import com.researchassistant.project.dto.ProjectBriefDto;
import com.researchassistant.project.entity.ResearchProjectStatus;
import com.researchassistant.project.service.ProjectAuthorizationService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

@Service
public class AcademicContextService {
    private final ProjectAuthorizationService authorization;
    private final ResearchReportRepository reports;
    private final ResearchReportSectionRepository sections;
    private final MethodologyRepository methods;
    private final JdbcTemplate jdbc;
    private final ObjectMapper json=new ObjectMapper();
    @org.springframework.beans.factory.annotation.Autowired private ProjectDecisionService decisions;
    public AcademicContextService(ProjectAuthorizationService authorization,ResearchReportRepository reports,
            ResearchReportSectionRepository sections,MethodologyRepository methods,JdbcTemplate jdbc) {
        this.authorization=authorization;this.reports=reports;this.sections=sections;this.methods=methods;this.jdbc=jdbc;
    }
    @Transactional(readOnly=true)
    public AcademicProjectContext load(UUID projectId,UUID reportId,User user,boolean edit) {
        var project=(edit?authorization.requireProjectEditor(projectId,user):authorization.requireProjectViewer(projectId,user)).project();
        if(project.getStatus()==ResearchProjectStatus.TRASHED)throw new ResponseStatusException(HttpStatus.CONFLICT,"Restore this project before using academic context.");
        ResearchReport report=reportId==null?null:reports.findById(reportId).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Report not found."));
        if(report!=null&&!report.getProject().getId().equals(projectId))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Report is outside this project.");
        if(report==null) {
            var available=reports.findAllByProjectIdOrderByUpdatedAtDesc(projectId,org.springframework.data.domain.PageRequest.of(0,2)).getContent();
            if(available.size()==1)report=available.getFirst();
        }
        String type=report==null?"OTHER":AcademicDocumentPolicy.resolve(report).name();
        var institution=new LinkedHashMap<String,String>();
        put(institution,"Institution",project.getInstitution());put(institution,"Programme",project.getProgramme());put(institution,"Department",project.getDepartment());
        put(institution,"Supervisor",project.getSupervisor());put(institution,"Academic Year",project.getAcademicYear());put(institution,"Study Area",project.getStudyArea());put(institution,"Research Type",project.getResearchType());put(institution,"Course",project.getCourseName());
        var objectives=jdbc.query("select id,text from research_objectives where project_id=? order by display_order,id",(rs,n)->new AcademicProjectContext.Artifact(rs.getObject(1,UUID.class),rs.getString(2),null),projectId);
        var questions=jdbc.query("select id,text,objective_id from research_questions where project_id=? order by display_order,id",(rs,n)->new AcademicProjectContext.Artifact(rs.getObject(1,UUID.class),rs.getString(2),rs.getObject(3,UUID.class)),projectId);
        var hypotheses=jdbc.query("select id,text from research_hypotheses where project_id=? order by created_at,id",(rs,n)->new AcademicProjectContext.Artifact(rs.getObject(1,UUID.class),rs.getString(2),null),projectId);
        String problem=String.join("\n",jdbc.queryForList("select statement from research_problems where project_id=? order by created_at desc,id",String.class,projectId));
        String methodology=methods.findAllByProjectIdOrderByRevisionNumberDesc(projectId).stream().filter(m->(Set.of(com.researchassistant.common.enums.ContentOrigin.USER,com.researchassistant.common.enums.ContentOrigin.IMPORTED).contains(m.getOrigin())||m.getStatus()==com.researchassistant.methodology.entity.MethodologyStatus.ACTIVE)&&!Set.of(com.researchassistant.methodology.entity.MethodologyStatus.ARCHIVED,com.researchassistant.methodology.entity.MethodologyStatus.SUPERSEDED).contains(m.getStatus())).findFirst().map(m->String.join("; ",nonblank(m.getDesignType()==com.researchassistant.methodology.entity.ResearchDesignType.UNSPECIFIED?null:"Research design: "+m.getDesignType(),m.getDesignDescription()==null?null:"Project approach: "+m.getDesignDescription(),m.getStudySetting()==null?null:"Study setting: "+m.getStudySetting(),m.getRationale(),m.getStudyPeriod()==null?null:"Study period: "+m.getStudyPeriod()))+methodFacts(m.getId())).orElse("");
        var gaps=jdbc.queryForList("select approved_text from project_gaps where project_id=? and status='ACCEPTED'",String.class,projectId);
        var approved=report==null?List.<AcademicProjectContext.ApprovedContent>of():sections.findAllByChapterReportId(report.getId()).stream().filter(s->s.getStatus()==ReportSectionStatus.ACCEPTED)
                .map(s->new AcademicProjectContext.ApprovedContent(s.getId(),s.resolveSemanticPurpose().name(),s.getHeading(),Objects.toString(s.getPlainText(),Objects.toString(s.getContent(),"")))).toList();
        String gap=gaps.isEmpty()?approved.stream().filter(s->s.purpose().equals("RESEARCH_GAP")).map(AcademicProjectContext.ApprovedContent::text).findFirst().orElse(""):gaps.getFirst();
        long completed=number("select count(*) from analysis_runs r where r.project_id=? and r.status='COMPLETED' and exists(select 1 from analysis_results x where x.analysis_run_id=r.id and x.generated_by<>'AI_GENERATED')",projectId);
        long results=number("select count(*) from analysis_results x join analysis_runs r on r.id=x.analysis_run_id where x.project_id=? and r.project_id=x.project_id and r.status='COMPLETED' and x.generated_by<>'AI_GENERATED'",projectId);
        long findings=number("select count(*) from research_findings where project_id=? and status in ('REVIEWED','APPROVED')",projectId);
        // A figure, photograph, declared brief status or uploaded literature alone does not establish completion.
        long implementation=number("select count(*) from project_evidence where project_id=? and evidence_type='SYSTEM_OUTPUT' and coalesce(source_type,'')<>'AI_GENERATED' and coalesce(generation_source,'') not like 'AI%' and (storage_object_id is not null or storage_key is not null or coalesce(metadata_json,'')<>'')",projectId);
        long tests=number("select count(*) from project_evidence where project_id=? and evidence_type='TEST_RESULT' and coalesce(source_type,'')<>'AI_GENERATED' and coalesce(generation_source,'') not like 'AI%' and (storage_object_id is not null or storage_key is not null or coalesce(metadata_json,'')<>'')",projectId);
        implementation+=number("select count(*) from project_work_records where project_id=? and kind='IMPLEMENTATION' and status in ('IMPLEMENTED','VERIFIED') and length(trim(coalesce(implementation_notes,'')))>0",projectId);
        tests+=number("select count(*) from project_work_records where project_id=? and kind='TEST_CASE' and status in ('PASSED','FAILED') and length(trim(coalesce(actual_result,'')))>0",projectId);
        var implementationContext=new ArrayList<>(evidenceText(projectId,"SYSTEM_OUTPUT"));
        implementationContext.addAll(jdbc.queryForList("select record_code||' ['||status||'] '||title||': '||implementation_notes from project_work_records where project_id=? and kind='IMPLEMENTATION' and status in ('IMPLEMENTED','VERIFIED') and length(trim(coalesce(implementation_notes,'')))>0 order by updated_at desc,id limit 12",String.class,projectId));
        var testContext=new ArrayList<>(evidenceText(projectId,"TEST_RESULT"));
        testContext.addAll(jdbc.queryForList("select record_code||' ['||status||'] '||title||'; EXPECTED (not observation): '||coalesce(expected_result,'')||'; ACTUAL RECORDED: '||coalesce(actual_result,'Not recorded') from project_work_records where project_id=? and kind='TEST_CASE' order by updated_at desc,id limit 20",String.class,projectId));
        testContext.add("TEST COVERAGE: "+number("select count(*) from project_work_records where project_id=? and kind='TEST_CASE'",projectId)+" defined; "+number("select count(*) from project_work_records where project_id=? and kind='TEST_CASE' and status in ('PASSED','FAILED') and length(trim(coalesce(actual_result,'')))>0",projectId)+" have recorded executed actual results. Missing actual results and absent evidence must be acknowledged. Expected results are never observations.");
        String template=report==null?project.getActiveTemplateSource()+":"+project.getActiveTemplateVersion():report.getActiveTemplateSource()+":"+report.getActiveTemplateVersion()+":"+(report.getActiveGuideline()==null?"":report.getActiveGuideline().getId());
        return new AcademicProjectContext(project.getWorkspace().getId(),projectId,project.getWorkspaceType(),project.getAcademicProjectType(),type,project.getTitle(),project.getDescription(),institution,
                ProjectBriefDto.from(project.getProjectBrief()),project.getResearchAim(),objectives,questions,hypotheses,problem,methodology,gap,template,approved,new AcademicProjectContext.EvidenceState(implementation,tests,results,findings,
                    recordedResults(projectId),
                    implementationContext,testContext),decisions.forProject(projectId));
    }
    public String fingerprint(AcademicProjectContext c) {
        var facts=new LinkedHashMap<String,Object>();
        facts.put("identity",List.of(c.projectId(),Objects.toString(c.workspaceType(),""),Objects.toString(c.projectType(),""),c.documentType(),Objects.toString(c.title(),""),Objects.toString(c.description(),"")));
        facts.put("institution",c.institution());facts.put("brief",c.brief());facts.put("aim",c.aim());facts.put("objectives",c.objectives());facts.put("questions",c.questions());facts.put("hypotheses",c.hypotheses());
        facts.put("problem",c.problem());facts.put("methodology",c.methodology());facts.put("gap",c.approvedGap());facts.put("template",c.template());facts.put("evidence",c.evidence());
        facts.put("approvedDecisions",c.decisions().stream().filter(d->d.status().equals("APPROVED")).toList());
        return hash(write(facts));
    }
    public String write(Object value){try{return json.writeValueAsString(value);}catch(Exception e){throw new IllegalStateException("Academic context could not be serialized",e);}}
    public static String hash(String text){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));}catch(Exception e){throw new IllegalStateException(e);}}
    private List<String> recordedResults(UUID projectId) {
        var results=new ArrayList<>(jdbc.queryForList("select x.id::text||': '||x.summary||' '||coalesce(x.result_payload_json,'') from analysis_results x join analysis_runs r on r.id=x.analysis_run_id where x.project_id=? and r.project_id=x.project_id and r.status='COMPLETED' and x.generated_by<>'AI_GENERATED' order by x.created_at desc limit 12",String.class,projectId));
        results.addAll(jdbc.queryForList("select id::text||': '||title||' '||finding_text||' '||coalesce(evidence_summary,'') from research_findings where project_id=? and status in ('REVIEWED','APPROVED') order by display_order,id limit 12",String.class,projectId));
        return results.stream().map(v->v.substring(0,Math.min(4500,v.length()))).toList();
    }
    private List<String> evidenceText(UUID project,String type) {
        return jdbc.queryForList("select id::text||': '||coalesce(description,'')||' '||coalesce(metadata_json,'') from project_evidence where project_id=? and evidence_type=? and coalesce(source_type,'')<>'AI_GENERATED' and coalesce(generation_source,'') not like 'AI%' order by updated_at desc limit 10",String.class,project,type).stream().map(v->v.substring(0,Math.min(3500,v.length()))).toList();
    }
    private long number(String query,UUID project){return Objects.requireNonNull(jdbc.queryForObject(query,Long.class,project));}
    private String methodFacts(UUID methodology){var values=new ArrayList<String>();values.addAll(jdbc.queryForList("select 'Population: '||target_population_description||coalesce('; Population size: '||target_population_size::text,'') from study_populations where methodology_id=? and origin in ('USER','IMPORTED')",String.class,methodology));values.addAll(jdbc.queryForList("select 'Sampling method: '||technique||coalesce('; Sample size: '||planned_sample_size::text,'') from sampling_plans where methodology_id=? and origin in ('USER','IMPORTED')",String.class,methodology));values.addAll(jdbc.queryForList("select 'Data collection: '||name||' '||coalesce(description,'') from data_collection_methods where methodology_id=? and origin in ('USER','IMPORTED')",String.class,methodology));return values.isEmpty()?"":"; "+String.join("; ",values);}
    private void put(Map<String,String> values,String key,String value){if(value!=null&&!value.isBlank())values.put(key,value);}
    private List<String> nonblank(String... values){return Arrays.stream(values).filter(Objects::nonNull).filter(s->!s.isBlank()).toList();}
}
