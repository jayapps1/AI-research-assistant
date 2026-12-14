package com.researchassistant.projectwork;

import com.researchassistant.identity.entity.User;
import com.researchassistant.project.service.ProjectAuthorizationService;
import com.researchassistant.project.dto.ProjectBriefDto;
import com.researchassistant.template.service.TemplateIntelligenceService;
import com.researchassistant.template.dto.TemplateIntelligence.Module;
import com.researchassistant.analysis.entity.*;
import com.researchassistant.analysis.repository.ResearchReportRepository;
import com.researchassistant.analysis.repository.ResearchReportSectionRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import java.util.stream.Collectors;
import static com.researchassistant.projectwork.ProjectWorkDtos.*;

/** Project Work state projection, not the Phase 3 global readiness/traceability engine. No providers or credits. */
@Service
@Transactional(readOnly=true)
public class ProjectIntelligenceService {
    private final ProjectAuthorizationService auth;
    private final TemplateIntelligenceService templates;
    private final ProjectWorkRepository work;
    private final ResearchReportRepository reports;
    private final ResearchReportSectionRepository sections;
    private final JdbcTemplate jdbc;
    public ProjectIntelligenceService(ProjectAuthorizationService auth,TemplateIntelligenceService templates,ProjectWorkRepository work,
        ResearchReportRepository reports,ResearchReportSectionRepository sections,JdbcTemplate jdbc) {
        this.auth=auth;this.templates=templates;this.work=work;this.reports=reports;this.sections=sections;this.jdbc=jdbc;
    }
    public static boolean meaningful(String value) {
        if(value==null)return false;
        String clean=value.replaceAll("<[^>]*>"," ").replaceAll("&(?:nbsp|#160);"," ").trim();
        return clean.codePoints().filter(Character::isLetterOrDigit).count()>=20
            && !clean.matches("(?is)^(?:write|enter|add|insert|start writing|content goes here|placeholder)\\b.*")
            && !clean.equalsIgnoreCase("No content yet");
    }
    public Summary summary(UUID projectId,User user) {
        var access=auth.requireProjectViewer(projectId,user);
        var p=access.project();
        boolean editable=p.getStatus()!=com.researchassistant.project.entity.ResearchProjectStatus.TRASHED &&
            (Set.of(com.researchassistant.workspace.entity.WorkspaceRole.OWNER,com.researchassistant.workspace.entity.WorkspaceRole.ADMIN).contains(access.workspaceMembership().getRole()) ||
             access.projectMembership().map(member->Set.of(com.researchassistant.project.entity.ProjectRole.LEAD,com.researchassistant.project.entity.ProjectRole.EDITOR).contains(member.getRole())).orElse(false));
        var workflow=templates.workflow(projectId,user);
        var brief=ProjectBriefDto.from(p.getProjectBrief());
        var requirements=work.requirements(projectId);var records=work.records(projectId);
        var report=reports.findFirstByProjectIdOrderByUpdatedAtDesc(projectId).orElse(null);
        var saved=report==null?List.<ResearchReportSection>of():sections.findAllByChapterReportId(report.getId());
        var destinations=saved.stream().map(s->new ReportDestination(report.getId(),s.getChapter().getId(),s.getId(),s.getChapter().getTitle(),s.getHeading(),
            s.resolveSemanticPurpose().name(),s.getStatus().name(),meaningful(s.getPlainText())||meaningful(s.getContent()),
            reportRoute(projectId,report.getId(),s.getChapter().getId(),s.getId()))).toList();
        var destinationById=destinations.stream().collect(Collectors.toMap(ReportDestination::sectionId,v->v));
        var evidence=jdbc.query("""
            select e.id,e.evidence_type,e.caption,e.section_id,
              (coalesce(e.source_type,'') not like 'AI%' and coalesce(e.generation_source,'') not like 'AI%') empirical,
              (e.storage_key is not null or exists(select 1 from storage_objects so where so.id=e.storage_object_id and so.status='AVAILABLE')
                or (e.evidence_type='USER_NOTE' and length(trim(coalesce(e.description,'')))>0)) available
            from project_evidence e where e.project_id=? order by e.display_order,e.created_at,e.id
            """,(r,n)->{
                UUID sectionId=r.getObject("section_id",UUID.class);var target=destinationById.get(sectionId);
                return new EvidenceSummary(r.getObject("id",UUID.class),r.getString("evidence_type"),r.getString("caption"),sectionId,
                    target==null?null:target.chapterTitle()+" / "+target.heading(),r.getBoolean("empirical"),r.getBoolean("available"));
            },projectId);
        var datasets=jdbc.query("""
            select d.id,d.name,d.status,coalesce(r.total,0) records,coalesce(v.total,0) variables from research_datasets d
            left join (select dataset_id,count(*) total from dataset_records where dataset_id in (select id from research_datasets where project_id=?) group by dataset_id) r on r.dataset_id=d.id
            left join (select dataset_id,count(*) total from dataset_variables where dataset_id in (select id from research_datasets where project_id=?) group by dataset_id) v on v.dataset_id=d.id
            where d.project_id=? order by d.created_at,d.id
            """,(r,n)->new DatasetSummary(r.getObject("id",UUID.class),r.getString("name"),r.getString("status"),r.getLong("records"),r.getLong("variables"),
                "/app/projects/"+projectId+"/data?datasetId="+r.getObject("id",UUID.class)),projectId,projectId,projectId);
        var objectives=jdbc.query("select id,text from research_objectives where project_id=? order by display_order,id",(r,n)->new Objective(r.getObject(1,UUID.class),r.getString(2)),projectId);
        var facts=new ArrayList<LegacyFact>();
        if(brief!=null) {
            add(facts,"Problem",brief.problemBeingAddressed(),"Project Brief");add(facts,"Scope",brief.scope(),"Project Brief");
            add(facts,"Planned Features",String.join("; ",brief.coreFeatures()),"Project Brief (planned, not implementation proof)");
            for(var field:brief.customDetails())add(facts,field.label(),String.join("; ",field.values()),"Saved Project Brief / "+field.status());
        }
        jdbc.query("select label,value from academic_project_decisions where project_id=? and status='APPROVED' order by approved_at,id",r->{add(facts,r.getString(1),r.getString(2),"Approved Project Decision");},projectId);
        jdbc.query("select statement from research_problems where project_id=? order by created_at,id",r->{add(facts,"Problem Statement",r.getString(1),"Research Design");},projectId);
        jdbc.query("select title,design_description from methodologies where project_id=? order by revision_number desc limit 1",r->{add(facts,"Methodology",r.getString(2),"Saved Methodology / "+Objects.toString(r.getString(1),""));},projectId);
        jdbc.query("select target_population_description from study_populations where methodology_id in(select id from methodologies where project_id=?)",r->{add(facts,"Study Population",r.getString(1),"Saved Population");},projectId);
        jdbc.query("select technique,planned_sample_size from sampling_plans where methodology_id in(select id from methodologies where project_id=?)",r->{add(facts,"Sampling Technique",r.getString(1),"Saved Sampling Plan");add(facts,"Sample Size",r.getString(2),"Saved Sampling Plan");},projectId);
        // One aggregate round trip across existing operational research tables, never dataset values/file contents.
        var counts=jdbc.queryForMap("""
            select
              (select count(*) from research_instruments where project_id=? and status not in ('ARCHIVED','SUPERSEDED')) instruments,
              (select count(*) from participants where project_id=?) participants,
              (select count(*) from data_collection_sessions where project_id=?) collection,
              (select count(*) from analysis_runs where project_id=?) analyses,
              (select count(*) from analysis_runs where project_id=? and status='COMPLETED') completed_analyses
            """,projectId,projectId,projectId,projectId,projectId);
        Map<UUID,List<ResearchReportSection>> byChapter=saved.stream().collect(Collectors.groupingBy(s->s.getChapter().getId(),LinkedHashMap::new,Collectors.toList()));
        var coverage=new ArrayList<ChapterCoverage>();
        byChapter.forEach((id,rows)->{
            var required=rows.stream().filter(ResearchReportSection::isRequired).toList();
            int completed=(int)required.stream().filter(s->destinationById.get(s.getId()).savedContent()).count();
            coverage.add(new ChapterCoverage(id,rows.getFirst().getChapter().getTitle(),required.size(),completed,percent(completed,required.size())));
        });
        var states=new ArrayList<ModuleState>();
        for(var module:workflow.modules()) {
            var definition=ProjectWorkflowDefinitions.definition(module);
            var linked=destinations.stream().filter(s->list(module.sectionPurposes()).stream().anyMatch(v->v.name().equals(s.semanticPurpose())))
                .filter(s->!definition.key().equals("DATABASE")||s.heading().toLowerCase(Locale.ROOT).contains("database")||s.heading().toLowerCase(Locale.ROOT).contains("schema"))
                .filter(s->!definition.key().equals("SYSTEM_DESIGN")||!s.heading().toLowerCase(Locale.ROOT).contains("database")).toList();
            var relatedRecords=records.stream().filter(r->r.kind()==(definition.editor().equals("TESTING")?RecordKind.TEST_CASE:RecordKind.IMPLEMENTATION)).toList();
            var linkedEvidenceIds=relatedRecords.stream().flatMap(r->r.evidenceIds().stream()).collect(Collectors.toSet());
            var relevantEvidence=evidence.stream().filter(e->definition.editor().equals("EVIDENCE")||linked.stream().anyMatch(s->s.sectionId().equals(e.sectionId()))
                || definition.evidenceTypes().contains(e.type())||((definition.editor().equals("IMPLEMENTATION")||definition.editor().equals("TESTING"))&&linkedEvidenceIds.contains(e.id()))).toList();
            var checks=new ArrayList<Check>();
            for(String key:definition.checks()) {
                Check check=switch(key) {
                    case "DEFINITION"->gate(key,"Project problem / brief recorded",nonblank(p.getDescription())||fact(facts,"Problem","Problem Statement","Problem Being Addressed"));
                    case "OBJECTIVES"->gate(key,"Saved aim or objectives",nonblank(p.getResearchAim())||!objectives.isEmpty());
                    case "SCOPE"->gate(key,"Scope or boundaries recorded",brief!=null&&(nonblank(brief.scope())||!brief.scopeBoundaries().isEmpty()));
                    case "REQUIREMENTS"->{var required=requirements.stream().filter(Requirement::required).toList();yield new Check(key,"Required requirements confirmed (legacy notes count as documentation only)",
                        required.isEmpty()?0:(int)required.stream().filter(r->r.status()!=RequirementStatus.PROPOSED).count(),Math.max(1,required.size()));}
                    case "DESIGN"->gate(key,"Architecture or design decision recorded",fact(facts,"System Architecture","Architecture Pattern","System Design","Process Design","System Components"));
                    case "DATABASE"->gate(key,"Database schema / entities documented",fact(facts,"Database Entities","Database Relationships","Schema Notes","Database Design","Data Dictionary"));
                    case "IMPLEMENTATION","TESTING"->{
                        var required=relatedRecords.stream().filter(WorkRecord::required).toList();boolean testing=key.equals("TESTING");
                        int completed=(int)required.stream().filter(r->testing?TestingPolicy.executed(r):
                            (r.status()==WorkStatus.IMPLEMENTED||r.status()==WorkStatus.VERIFIED)&&nonblank(r.implementationNotes())&&hasEmpiricalEvidence(r,evidence)).count();
                        yield new Check(key,testing?"Required tests executed with actual results":"Required components implemented with notes and linked evidence",completed,Math.max(1,required.size()));
                    }
                    case "EVIDENCE"->gate(key,"Project evidence available",evidence.stream().anyMatch(EvidenceSummary::available));
                    case "METHODOLOGY"->gate(key,"Saved methodology documented",fact(facts,"Methodology","Research Design","Development Methodology"));
                    case "POPULATION"->gate(key,"Population documented",fact(facts,"Study Population","Population"));
                    case "SAMPLING"->gate(key,"Sampling documented",fact(facts,"Sampling Technique","Sampling Plan"));
                    case "INSTRUMENT"->gate(key,"Instrument persisted",number(counts,"instruments")>0);
                    case "COLLECTION"->gate(key,"Data collection recorded",number(counts,"collection")>0);
                    case "PARTICIPANTS"->gate(key,"Participants recorded",number(counts,"participants")>0);
                    case "DATASET"->gate(key,"Dataset has records, variables and READY validation status",datasets.stream().anyMatch(d->d.records()>0&&d.variables()>0&&d.status().equals("READY")));
                    case "REPORT_CONTENT"->new Check(key,"Required report sections have saved content",(int)saved.stream().filter(s->s.isRequired()&&destinationById.get(s.getId()).savedContent()).count(),Math.max(1,(int)saved.stream().filter(ResearchReportSection::isRequired).count()));
                    default->gate(key,"Saved notes / decisions",definition.decisionLabels().stream().anyMatch(label->fact(facts,label)));
                };checks.add(check);
            }
            var declaredFacts=workflow.sectionRequirements().stream().filter(t->t.required() && list(module.sectionPurposes()).contains(t.semanticPurpose()) && (!definition.key().equals("DATABASE") || t.heading().toLowerCase(Locale.ROOT).matches(".*(database|schema).*")) && (!definition.key().equals("SYSTEM_DESIGN") || !t.heading().toLowerCase(Locale.ROOT).matches(".*(database|schema).*")))
                .flatMap(t->list(t.validationPolicy()).stream()).filter(rule->rule.startsWith("FACT:")).map(rule->rule.substring(5).trim()).filter(rule->!rule.isBlank()).distinct().toList();
            if(!declaredFacts.isEmpty()) {
                checks.removeIf(c->c.key().equals("DESIGN")||c.key().equals("DATABASE"));
                for(var label:declaredFacts)checks.add(gate("FACT_"+label,"Required fact: "+label,fact(facts,label)));
            }
            var evidenceTypes=new LinkedHashSet<>(list(module.expectedEvidenceTypes()));
            for(var target:workflow.sectionRequirements()) {
                if(target.required()&&list(module.sectionPurposes()).contains(target.semanticPurpose())) {
                    if(definition.key().equals("DATABASE")&&!target.heading().toLowerCase(Locale.ROOT).matches(".*(database|schema).*"))continue;
                    if(definition.key().equals("SYSTEM_DESIGN")&&target.heading().toLowerCase(Locale.ROOT).contains("database"))continue;
                    evidenceTypes.addAll(list(target.evidenceExpectations()));
                }
            }
            if(definition.editor().equals("TESTING") && (!evidenceTypes.isEmpty() || !definition.evidenceTypes().isEmpty())) {
                var requiredTests=relatedRecords.stream().filter(WorkRecord::required).toList();
                checks.add(new Check("TEST_EVIDENCE","Required tests with empirical evidence",(int)requiredTests.stream().filter(t->TestingPolicy.evidence(t,evidence)).count(),Math.max(1,requiredTests.size())));
            }
            for(var type:evidenceTypes) {
                String canonical=switch(type){case "TEST_RESULTS"->"TEST_RESULT";case "IMPLEMENTATION_SCREENSHOT"->"SCREENSHOT";case "SCHEMA_DIAGRAM"->"ER_DIAGRAM";default->type;};
                if(type.equals("REQUIREMENTS_SPECIFICATION"))continue; // The structured requirement gate is the specification artifact.
                boolean empirical=definition.editor().equals("TESTING")||definition.editor().equals("IMPLEMENTATION");
                checks.add(gate("EVIDENCE_"+canonical,"Required evidence: "+canonical,evidence.stream().anyMatch(e->e.type().equals(canonical)&&e.available()&&(!empirical||e.empirical()))));
            }
            var missing=checks.stream().filter(c->c.completed()<c.total()).map(c->c.label()+" ("+c.completed()+"/"+c.total()+")").collect(Collectors.toCollection(ArrayList::new));
            boolean failed=definition.editor().equals("TESTING")&&relatedRecords.stream().anyMatch(r->r.status()==WorkStatus.FAILED||r.status()==WorkStatus.BLOCKED);
            if(requirements.isEmpty() && definition.key().equals("REQUIREMENTS") && fact(facts,"Project Requirements","Functional Requirements","System Requirements"))missing.add("LEGACY_DOCUMENTATION_AVAILABLE: review legacy prose and explicitly create structured requirements.");
            if(failed)missing.add("Failed or blocked tests require review; results were not changed automatically.");
            var status=status(checks,false);
            if(failed && status==ModuleStatus.COMPLETE)status=ModuleStatus.COMPLETED_WITH_FAILURES;
            boolean started=switch(definition.editor()) {
                case "REQUIREMENTS"->!requirements.isEmpty();
                case "IMPLEMENTATION","TESTING"->!relatedRecords.isEmpty();
                case "DATASETS"->!datasets.isEmpty();
                default->false;
            };
            if(status==ModuleStatus.NOT_STARTED&&started)status=ModuleStatus.IN_PROGRESS;
            if(status==ModuleStatus.COMPLETE&&definition.editor().equals("IMPLEMENTATION")&&relatedRecords.stream().anyMatch(r->r.required()&&r.status()!=WorkStatus.VERIFIED))status=ModuleStatus.READY_FOR_REVIEW;
            var actions=new ArrayList<Action>();
            if(!missing.isEmpty())actions.add(new Action("Continue "+module.label(),"/app/projects/"+projectId+"/research?module="+module.key()));
            if(!linked.isEmpty())actions.add(new Action("Open Report Section",linked.getFirst().targetRoute()));
            actions.add(new Action("Review Evidence","/app/projects/"+projectId+"/research?module=EVIDENCE"));
            if(definition.editor().equals("DATASETS"))actions.add(new Action("Open Dataset Workbench","/app/projects/"+projectId+"/data"));
            if(!datasets.isEmpty())actions.add(new Action("Open Analysis","/app/projects/"+projectId+"/analysis"));
            states.add(new ModuleState(module.key(),module.label(),definition.description(),definition.editor(),states.size()+1,module.required(),status,
                completion(checks),(int)relevantEvidence.stream().filter(EvidenceSummary::available).count(),linked,missing,actions,
                editable?List.of(definition.editor()):List.of("VIEW"),definition.decisionLabels(),checks));
        }
        var identity=new Identity(projectId,p.getTitle(),p.getWorkspaceType(),p.getAcademicProjectType(),p.getDescription(),p.getResearchAim(),p.getResearchType(),
            p.getInstitution(),p.getDepartment(),p.getProgramme(),p.getSupervisor(),p.getAcademicYear(),brief);
        var stages=states.stream().filter(m->m.status()!=ModuleStatus.NOT_STARTED&&m.status()!=ModuleStatus.COMPLETE)
            .map(m->switch(m.editor()){case "IMPLEMENTATION"->"IMPLEMENTATION";case "TESTING"->"TESTING";case "DECISIONS"->"DESIGN";case "REPORT"->"REPORTING";default->"PLANNING";}).distinct().toList();
        return new Summary(identity,editable,report==null?null:report.getId(),workflow,p.getWorkspaceType().name()+"_"+Objects.toString(p.getAcademicProjectType(),Objects.toString(p.getResearchType(),"GENERAL")),
            states.stream().anyMatch(ModuleState::required)&&states.stream().filter(ModuleState::required).allMatch(m->m.status()==ModuleStatus.COMPLETE)?"COMPLETE":states.stream().anyMatch(m->m.status()!=ModuleStatus.NOT_STARTED)?"IN_PROGRESS":"NOT_STARTED",overall(states),stages,
            states,evidence,datasets,coverage,destinations,facts,objectives,requirements,records,number(counts,"analyses"),number(counts,"completed_analyses"),workflow.warnings());
    }
    private static boolean hasEmpiricalEvidence(WorkRecord record,List<EvidenceSummary> evidence) {return evidence.stream().anyMatch(e->e.available()&&e.empirical()&&record.evidenceIds().contains(e.id()));}
    private static String reportRoute(UUID project,UUID report,UUID chapter,UUID section) {return "/app/projects/"+project+"/report?reportId="+report+"&chapterId="+chapter+"&sectionId="+section;}
    private static Check gate(String key,String label,boolean yes) {return new Check(key,label,yes?1:0,1);}
    public static Integer percent(int complete,int total) {return total<=0?null:(int)Math.floor(100.0*complete/total);}
    public static Integer completion(List<Check> checks) {return percent(checks.stream().mapToInt(Check::completed).sum(),checks.stream().mapToInt(Check::total).sum());}
    public static Integer overall(List<ModuleState> states) {return completion(states.stream().filter(ModuleState::required).flatMap(m->m.checks().stream()).toList());}
    public static ModuleStatus status(List<Check> checks,boolean blocked) {
        if(blocked)return ModuleStatus.BLOCKED;
        if(checks.isEmpty()||checks.stream().mapToInt(Check::completed).sum()==0)return ModuleStatus.NOT_STARTED;
        if(checks.stream().allMatch(c->c.completed()>=c.total()))return ModuleStatus.COMPLETE;
        if(checks.stream().anyMatch(c->c.key().startsWith("EVIDENCE_")&&c.completed()<c.total()))return ModuleStatus.MISSING_EVIDENCE;
        return ModuleStatus.IN_PROGRESS;
    }
    private static boolean fact(List<LegacyFact> facts,String... labels) {return facts.stream().anyMatch(f->Arrays.stream(labels).anyMatch(l->l.equalsIgnoreCase(f.label()))&&nonblank(f.value()));}
    private static void add(List<LegacyFact> facts,String label,String value,String source) {if(nonblank(value))facts.add(new LegacyFact(label,value,source));}
    private static boolean nonblank(String value) {return value!=null&&!value.isBlank();}
    private static long number(Map<String,Object> values,String key) {return ((Number)values.getOrDefault(key,0)).longValue();}
    private static <T> List<T> list(List<T> values) {return values==null?List.of():values;}
}
