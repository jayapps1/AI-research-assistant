package com.researchassistant.projectwork;

import com.researchassistant.identity.entity.User;
import com.researchassistant.project.service.ProjectAuthorizationService;
import com.researchassistant.template.service.TemplateIntelligenceService;
import com.researchassistant.common.error.CodedApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static com.researchassistant.projectwork.ProjectWorkDtos.*;

@Service
@Transactional(readOnly=true)
public class ProjectWorkService {
    private final ProjectAuthorizationService auth;
    private final ProjectWorkRepository repository;
    private final TemplateIntelligenceService templates;
    public ProjectWorkService(ProjectAuthorizationService auth,ProjectWorkRepository repository,TemplateIntelligenceService templates) {
        this.auth=auth;this.repository=repository;this.templates=templates;
    }
    public List<Requirement> requirements(UUID project,User user) {auth.requireProjectViewer(project,user);return repository.requirements(project);}
    public List<WorkRecord> records(UUID project,User user) {auth.requireProjectViewer(project,user);return repository.records(project);}
    private void editable(UUID project,User user,String editor) {
        var p=auth.requireProjectEditor(project,user).project();
        if(p.getStatus()==com.researchassistant.project.entity.ResearchProjectStatus.TRASHED)throw invalid("Restore the project before editing work.");
        boolean supported=templates.workflow(project,user).modules().stream().anyMatch(m -> ProjectWorkflowDefinitions.definition(m).editor().equals(editor));
        if(!supported)throw new CodedApiException(HttpStatus.CONFLICT,"PROJECT_MODULE_NOT_SUPPORTED","The selected workflow does not support this work module. Existing records are preserved.");
    }
    private static List<UUID> ids(UUID id) {return id==null?List.of():List.of(id);}
    private void ownership(UUID project,String table,Collection<UUID> ids) {
        if(!repository.owns(table,project,ids))throw new CodedApiException(HttpStatus.FORBIDDEN,"CROSS_PROJECT_ACCESS_DENIED","Linked resources must belong to the selected project.");
    }
    @Transactional public Requirement createRequirement(UUID project,User user,RequirementInput input) {
        editable(project,user,"REQUIREMENTS");ownership(project,"research_objectives",input.linkedObjectiveIds());
        UUID id=UUID.randomUUID();String prefix=switch(input.type()) {case FUNCTIONAL->"FR";case NON_FUNCTIONAL->"NFR";case CONSTRAINT->"CON";case ACTOR->"ACT";case USE_CASE->"UC";};
        repository.createRequirement(id,project,repository.allocate(project,prefix),input,user.getId());
        return repository.requirements(project).stream().filter(r->r.id().equals(id)).findFirst().orElseThrow();
    }
    @Transactional public Requirement updateRequirement(UUID project,UUID id,User user,RequirementInput input) {
        editable(project,user,"REQUIREMENTS");
        var existing=repository.requirements(project).stream().filter(r->r.id().equals(id)).findFirst().orElseThrow(ProjectWorkService::notFound);
        if(existing.type()!=input.type())throw invalid("Requirement type is immutable; preserve the allocated requirement code.");
        ownership(project,"research_objectives",input.linkedObjectiveIds());version(input.expectedVersion());
        if(repository.updateRequirement(project,id,input)!=1)throw conflict();
        return repository.requirements(project).stream().filter(r->r.id().equals(id)).findFirst().orElseThrow();
    }
    public static void validate(WorkInput input) {
        var allowed=input.kind()==RecordKind.TEST_CASE?Set.of(WorkStatus.NOT_EXECUTED,WorkStatus.IN_PROGRESS,WorkStatus.PASSED,WorkStatus.FAILED,WorkStatus.BLOCKED):Set.of(WorkStatus.PLANNED,WorkStatus.IN_PROGRESS,WorkStatus.IMPLEMENTED,WorkStatus.VERIFIED,WorkStatus.BLOCKED);
        if(!allowed.contains(input.status()))throw invalid("Status is not valid for this record type.");
        if(input.kind()==RecordKind.TEST_CASE) {
            if(input.testType()==null)throw invalid("A test type is required.");
            if((input.status()==WorkStatus.PASSED||input.status()==WorkStatus.FAILED)&&(input.actualResult()==null||input.actualResult().isBlank()))
                throw invalid("Record an actual result before marking a test passed or failed. Expected results are not actual results.");
        }
    }
    private void validateLinks(UUID project,WorkInput input) {
        validate(input);ownership(project,"project_work_requirements",ids(input.linkedRequirementId()));
        ownership(project,"research_objectives",ids(input.linkedObjectiveId()));ownership(project,"project_evidence",input.evidenceIds());
        if(input.linkedReportSectionId()!=null&&!repository.ownsSection(project,input.linkedReportSectionId()))
            throw new CodedApiException(HttpStatus.FORBIDDEN,"CROSS_PROJECT_ACCESS_DENIED","The report section is outside the selected project.");
    }
    @Transactional public WorkRecord createRecord(UUID project,User user,WorkInput input) {
        editable(project,user,input.kind()==RecordKind.TEST_CASE?"TESTING":"IMPLEMENTATION");validateLinks(project,input);
        UUID id=UUID.randomUUID();repository.createRecord(id,project,repository.allocate(project,input.kind()==RecordKind.TEST_CASE?"TEST":"IMP"),input,user.getId());
        return repository.records(project).stream().filter(r->r.id().equals(id)).findFirst().orElseThrow();
    }
    @Transactional public WorkRecord updateRecord(UUID project,UUID id,User user,WorkInput input) {
        editable(project,user,input.kind()==RecordKind.TEST_CASE?"TESTING":"IMPLEMENTATION");
        var record=repository.records(project).stream().filter(r->r.id().equals(id)).findFirst().orElseThrow(ProjectWorkService::notFound);
        if(record.kind()!=input.kind())throw invalid("Record kind cannot be changed.");
        validateLinks(project,input);version(input.expectedVersion());
        if(repository.updateRecord(project,id,input)!=1)throw conflict();
        return repository.records(project).stream().filter(r->r.id().equals(id)).findFirst().orElseThrow();
    }
    private static void version(Long value) {if(value==null)throw invalid("An expected version is required when editing existing work.");}
    private static CodedApiException invalid(String message) {return new CodedApiException(HttpStatus.BAD_REQUEST,"PROJECT_MODULE_DATA_INVALID",message);}
    private static CodedApiException notFound() {return new CodedApiException(HttpStatus.NOT_FOUND,"PROJECT_WORK_RECORD_NOT_FOUND","Work record not found in this project.");}
    private static CodedApiException conflict() {return new CodedApiException(HttpStatus.CONFLICT,"PROJECT_WORK_VERSION_CONFLICT","This record changed. Reload before saving your edits.");}
}
