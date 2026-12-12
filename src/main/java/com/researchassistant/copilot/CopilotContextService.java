package com.researchassistant.copilot;

import com.researchassistant.identity.entity.User;
import com.researchassistant.project.service.ProjectAuthorizationService;
import com.researchassistant.projectwork.ProjectIntelligenceService;
import com.researchassistant.projectwork.ProjectWorkDtos.*;
import com.researchassistant.intelligence.ProjectReadinessService;
import com.researchassistant.analysis.service.AcademicSectionGenerationService;
import com.researchassistant.ai.provider.AiProviderRegistry;
import com.researchassistant.common.error.CodedApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static com.researchassistant.copilot.CopilotDtos.*;
import com.researchassistant.copilot.CopilotDtos.Action;
import com.researchassistant.copilot.CopilotDtos.Identity;

@Service
@Transactional(readOnly=true)
public class CopilotContextService {
    private final ProjectAuthorizationService auth;
    private final ProjectIntelligenceService projects;
    private final ProjectReadinessService readiness;
    private final AcademicSectionGenerationService generation;
    private final AiProviderRegistry providers;
    private final JdbcTemplate jdbc;
    public CopilotContextService(ProjectAuthorizationService auth, ProjectIntelligenceService projects,
        ProjectReadinessService readiness, AcademicSectionGenerationService generation, AiProviderRegistry providers, JdbcTemplate jdbc) {
        this.auth=auth;this.projects=projects;this.readiness=readiness;this.generation=generation;this.providers=providers;this.jdbc=jdbc;
    }
    private static CodedApiException invalid(String message) {return new CodedApiException(HttpStatus.BAD_REQUEST,"COPILOT_CROSS_PROJECT_CONTEXT",message);}
    private void owns(UUID project,String table,UUID id) {
        if(id==null)return;
        if(!Set.of("research_objectives","project_work_requirements","project_work_records","research_datasets","analysis_runs","research_findings","project_evidence","documents","research_reports").contains(table))throw new IllegalArgumentException("Unsupported ownership resource");
        if(!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from "+table+" where id=? and project_id=?)",Boolean.class,id,project)))throw invalid("Every selected resource must belong to this project.");
    }
    private static <T> List<T> list(List<T> value) {return value==null?List.of():value;}
    public Context context(UUID project,User user,Selection input) {
        var access=auth.requireProjectViewer(project,user);
        owns(project,"research_objectives",input.objectiveId());owns(project,"project_work_requirements",input.requirementId());
        owns(project,"project_work_records",input.testCaseId());owns(project,"research_datasets",input.datasetId());
        owns(project,"analysis_runs",input.analysisRunId());owns(project,"research_findings",input.findingId());owns(project,"research_reports",input.reportId());
        for(var id:list(input.evidenceIds()))owns(project,"project_evidence",id);
        for(var id:list(input.documentIds()))owns(project,"documents",id);
        if(input.chapterId()!=null&&!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from research_report_chapters c join research_reports r on r.id=c.report_id where c.id=? and r.project_id=? and (?::uuid is null or r.id=?))",Boolean.class,input.chapterId(),project,input.reportId(),input.reportId())))throw invalid("Chapter is not in the selected project/report.");
        if(input.sectionId()!=null&&!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from research_report_sections s join research_report_chapters c on c.id=s.chapter_id join research_reports r on r.id=c.report_id where s.id=? and r.project_id=? and (?::uuid is null or r.id=?) and (?::uuid is null or c.id=?))",Boolean.class,input.sectionId(),project,input.reportId(),input.reportId(),input.chapterId(),input.chapterId())))throw invalid("Section is not in the selected project/report/chapter.");
        if(input.analysisRunId()!=null&&!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from analysis_runs where id=? and (?::uuid is null or objective_id=?) and (?::uuid is null or dataset_id=?))",Boolean.class,input.analysisRunId(),input.objectiveId(),input.objectiveId(),input.datasetId(),input.datasetId())))throw invalid("Analysis does not match the selected objective/dataset.");
        if(input.testCaseId()!=null&&!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from project_work_records where id=? and kind='TEST_CASE')",Boolean.class,input.testCaseId())))throw invalid("Selected resource is not a test case.");
        var summary=projects.summary(project,user);
        var module=summary.modules().stream().filter(m->m.key().equals(input.moduleKey())).findFirst().orElseGet(()->input.sectionId()!=null?summary.modules().stream().filter(m->m.linkedReportSections().stream().anyMatch(target->target.sectionId().equals(input.sectionId()))).findFirst().orElse(null):input.area()==Area.PROJECT_WORK&&!summary.modules().isEmpty()?summary.modules().getFirst():null);
        if(input.moduleKey()!=null&&module==null)throw new CodedApiException(HttpStatus.BAD_REQUEST,"COPILOT_CONTEXT_INVALID","The selected module is not declared by this workflow.");
        var objective=summary.objectives().stream().filter(o->o.id().equals(input.objectiveId())).findFirst().orElse(null);
        var destinations=summary.reportSections().stream().filter(s->input.sectionId()!=null?s.sectionId().equals(input.sectionId()):module!=null?module.linkedReportSections().stream().anyMatch(x->x.sectionId().equals(s.sectionId())):false).toList();
        Set<UUID> sectionIds=new HashSet<>();destinations.forEach(s->sectionIds.add(s.sectionId()));
        var records=summary.workRecords().stream().filter(w->input.testCaseId()!=null?w.id().equals(input.testCaseId()):input.requirementId()!=null?input.requirementId().equals(w.linkedRequirementId()):objective!=null?objective.id().equals(w.linkedObjectiveId())||summary.requirements().stream().anyMatch(r->r.id().equals(w.linkedRequirementId())&&r.linkedObjectiveIds().contains(objective.id())):input.sectionId()!=null?sectionIds.contains(w.linkedReportSectionId())||destinations.stream().anyMatch(s->s.semanticPurpose().equals("TESTING"))&&w.kind()==RecordKind.TEST_CASE:module!=null?module.editor().equals("TESTING")?w.kind()==RecordKind.TEST_CASE:module.editor().equals("IMPLEMENTATION")?w.kind()==RecordKind.IMPLEMENTATION:false:false).toList();
        var tests=records.stream().filter(w->w.kind()==RecordKind.TEST_CASE).toList();
        Set<UUID> evidenceIds=new HashSet<>(list(input.evidenceIds()));records.forEach(w->evidenceIds.addAll(w.evidenceIds()));
        var evidence=summary.evidence().stream().filter(e->evidenceIds.contains(e.id())||sectionIds.contains(e.sectionId())||(module!=null&&module.editor().equals("EVIDENCE"))).limit(30).toList();
        int executed=(int)tests.stream().filter(t->t.actualResult()!=null&&!t.actualResult().isBlank()&&Set.of(WorkStatus.PASSED,WorkStatus.FAILED).contains(t.status())).count();
        var testing=new TestSummary(tests.size(),executed,(int)tests.stream().filter(t->t.status()==WorkStatus.PASSED&&t.actualResult()!=null&&!t.actualResult().isBlank()).count(),(int)tests.stream().filter(t->t.status()==WorkStatus.FAILED&&t.actualResult()!=null&&!t.actualResult().isBlank()).count(),tests.size()-executed,(int)tests.stream().filter(t->evidence.stream().anyMatch(e->t.evidenceIds().contains(e.id())&&e.available()&&e.empirical())).count());
        var requirements=summary.requirements().stream().filter(r->input.requirementId()!=null?r.id().equals(input.requirementId()):objective!=null?r.linkedObjectiveIds().contains(objective.id()):module!=null&&module.editor().equals("REQUIREMENTS")).limit(20).toList();
        var facts=new ArrayList<Fact>();
        if(summary.project().description()!=null)facts.add(new Fact("Project description",summary.project().description(),"PROJECT_FACT"));
        if(summary.project().aim()!=null)facts.add(new Fact("Project aim",summary.project().aim(),"PROJECT_FACT"));
        summary.objectives().stream().filter(o->input.objectiveId()==null||o.id().equals(input.objectiveId())).limit(10).forEach(o->facts.add(new Fact("Objective",o.text(),"PROJECT_FACT")));
        summary.legacyFacts().stream().filter(f->module!=null&&module.decisionLabels().stream().anyMatch(label->label.equalsIgnoreCase(f.label()))).limit(16).forEach(f->facts.add(new Fact(f.label(),f.value(),"USER_DECISION_OR_SAVED_PROJECT_CONTEXT: "+f.source())));
        var results=jdbc.query("""
            select r.id,r.analysis_run_id,a.dataset_id,a.analysis_type,r.generated_by,coalesce(r.parameters_snapshot,a.parameters_json) parameters,r.result_payload_json,r.summary
            from analysis_results r join analysis_runs a on a.id=r.analysis_run_id
            where a.project_id=? and a.status='COMPLETED' and
             ((?::uuid is not null and a.id=?) or (?::uuid is null and ?::uuid is not null and a.objective_id=?) or
              (?::uuid is null and ?::uuid is null and ?::uuid is not null and a.dataset_id=?))
            order by r.created_at desc,r.id limit 10
            """,(r,n)->new EmpiricalResult(r.getObject(1,UUID.class),r.getObject(2,UUID.class),r.getObject(3,UUID.class),r.getString(4),r.getString(5),r.getString(6),r.getString(7),r.getString(8)),project,input.analysisRunId(),input.analysisRunId(),input.analysisRunId(),input.objectiveId(),input.objectiveId(),input.analysisRunId(),input.objectiveId(),input.datasetId(),input.datasetId());
        var objectiveDatasetIds=input.objectiveId()==null?List.<UUID>of():jdbc.queryForList("select distinct dataset_id from analysis_runs where project_id=? and objective_id=? and dataset_id is not null",UUID.class,project,input.objectiveId());
        var datasets=summary.datasets().stream().filter(d->d.id().equals(input.datasetId())||objectiveDatasetIds.contains(d.id())||results.stream().anyMatch(r->d.id().equals(r.datasetId()))).toList();
        var ready=readiness.readiness(project,user);
        var sectionReady=ready.sections().stream().filter(s->s.sectionId().equals(input.sectionId())).findFirst().orElse(null);
        var caps=input.sectionId()==null?null:generation.capabilities(input.sectionId(),user);
        var documents=jdbc.query("select id,title from documents where project_id=? and status='READY' order by created_at,id limit 100",(r,n)->new DocumentOption(r.getObject(1,UUID.class),r.getString(2)),project);
        boolean provider=providers.generation().available();
        String blocked=provider?null:"AI generation provider is unavailable. Deterministic context and navigation remain available.";
        var actions=new ArrayList<Action>();
        actions.add(new Action(ActionType.ASK,"Ask about this context",provider,blocked,null,true));
        if(input.area()==Area.ANALYSIS)actions.add(new Action(ActionType.EXPLAIN_RESULTS,"Explain saved results",provider&&!results.isEmpty(),results.isEmpty()?"Complete analysis before requesting empirical interpretation.":blocked,null,true));
        for(var target:destinations)actions.add(new Action(ActionType.OPEN_SECTION_ASSISTANT,"Open drafting assistant: "+target.heading(),summary.editable(),summary.editable()?null:"Project editor access is required.",target.targetRoute()+"&draft=1",false));
        summary.modules().stream().filter(m->m.editor().equals("EVIDENCE")).findFirst().ifPresent(m->actions.add(new Action(ActionType.OPEN_EVIDENCE,"Review project evidence",true,null,"/app/projects/"+project+"/research?module="+m.key(),false)));
        actions.add(new Action(ActionType.OPEN_STUDIO,"Open AI Studio",true,null,"/app/projects/"+project+"/assistant",false));
        var warnings=new ArrayList<String>();
        if(!provider)warnings.add(blocked);
        if(input.area()==Area.ANALYSIS&&results.isEmpty())warnings.add("No completed empirical result is selected. No statistical findings may be invented.");
        if(tests.size()>executed)warnings.add((tests.size()-executed)+" tests do not have an executed actual result. Expected results are not observations.");
        boolean stale=input.sectionId()!=null&&destinations.stream().anyMatch(ReportDestination::savedContent)&&Boolean.TRUE.equals(jdbc.queryForObject("""
            select exists(select 1 from research_report_sections s where s.id=? and (s.source_out_of_date=true or
             exists(select 1 from project_work_records w where w.project_id=? and w.linked_report_section_id=s.id and w.updated_at>s.updated_at) or
             exists(select 1 from project_evidence e where e.project_id=? and e.section_id=s.id and e.updated_at>s.updated_at)))
            """,Boolean.class,input.sectionId(),project,project));
        if(stale)warnings.add("Linked project sources changed after this section was saved. Review updates; the saved report was not rewritten.");
        var purposes=destinations.stream().map(ReportDestination::semanticPurpose).toList();
        var templateRequirements=summary.workflow().sectionRequirements().stream().filter(s->purposes.contains(s.semanticPurpose().name())).toList();
        return new Context(new Identity(project,access.project().getWorkspace().getId(),summary.project().title(),summary.project().workspaceType().name(),summary.workflowType(),summary.workflow().templateId(),summary.workflow().templateName()),input,
            !destinations.isEmpty()?destinations.getFirst().heading():objective!=null?objective.text():module!=null?module.label():input.area().name(),objective,facts,requirements,records.stream().limit(20).toList(),testing,datasets,results,evidence,destinations,templateRequirements,sectionReady,ready.overallReadiness(),ready.reportReadiness(),ready.nextActions(),documents,caps,actions,warnings,stale);
    }
}
