package com.researchassistant.academic.quality;

import com.researchassistant.academic.context.*;
import com.researchassistant.analysis.entity.*;
import com.researchassistant.analysis.repository.*;
import com.researchassistant.analysis.service.ReportRichTextService;
import com.researchassistant.identity.entity.User;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;

@Service
public class AcademicQualityService {
    public record Finding(String key,String severity,String code,String message,UUID artifactId,List<UUID> relatedIds,boolean ignored) {}
    public record View(UUID reportId,String documentType,String policy,String fingerprint,List<Finding> findings,List<AcademicQualityEngine.ObjectiveMapping> mappings,List<AcademicLifecycleChecks.Completeness> completeness,List<ClaimSupport> claimSupport) {}
    public record ClaimSupport(UUID sectionId,UUID referenceId,String claim,String evidence,String status,String reason) {}
    public record CheckRequest(@NotNull UUID sectionId,@Size(max=1000000) String content,@Size(max=1000000) String contentJson) {}
    public record DocumentCheckRequest(@NotBlank @Size(max=5000000) String contentJson) {}
    public record ReviewRequest(@NotBlank String issueKey,@NotBlank String fingerprint,@NotBlank String action,@Size(max=1000) String note) {}
    private final AcademicContextService context;
    private final AcademicQualityEngine engine;
    private final ResearchReportRepository reports;
    private final ResearchReportSectionRepository sections;
    private final ReportRichTextService text;
    private final JdbcTemplate jdbc;
    public AcademicQualityService(AcademicContextService context,AcademicQualityEngine engine,ResearchReportRepository reports,
            ResearchReportSectionRepository sections,ReportRichTextService text,JdbcTemplate jdbc) {
        this.context=context;this.engine=engine;this.reports=reports;this.sections=sections;this.text=text;this.jdbc=jdbc;
    }
    @org.springframework.beans.factory.annotation.Autowired
    private com.researchassistant.reference.repository.ProjectReferenceRepository projectReferences;
    @org.springframework.beans.factory.annotation.Autowired
    private com.researchassistant.reference.service.CitationFormattingService citations;
    @org.springframework.beans.factory.annotation.Autowired
    private com.researchassistant.reference.service.ReferenceDuplicateDetectionService duplicates;

    @org.springframework.beans.factory.annotation.Autowired
    private ReportDocumentVersionRepository documentVersions;
    @org.springframework.beans.factory.annotation.Autowired
    private AcademicDocumentBindings documentBindings;
    @org.springframework.beans.factory.annotation.Autowired
    private com.researchassistant.evidence.service.ProjectEvidenceNumberingService artifactNumbering;
    @org.springframework.beans.factory.annotation.Autowired
    private com.researchassistant.reference.metadata.ReferenceMetadataAssessmentService metadataAssessment;
    @org.springframework.beans.factory.annotation.Autowired private AcademicLifecycleChecks lifecycle;

    @Transactional(readOnly=true)
    public View validate(UUID reportId,User user){return assess(reportId,user,null,false);}
    @Transactional(readOnly=true)
    public View preview(UUID reportId,User user,CheckRequest request){return assess(reportId,user,request,true);}
    @Transactional(readOnly=true)
    public View previewDocument(UUID reportId,User user,DocumentCheckRequest request) {
        if(!text.isValidDocumentJson(request.contentJson()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Draft document JSON is invalid.");
        return assess(reportId,user,null,true,request.contentJson());
    }
    private View assess(UUID reportId,User user,CheckRequest request,boolean edit){return assess(reportId,user,request,edit,null);}
    private View assess(UUID reportId,User user,CheckRequest request,boolean edit,String candidateDocument) {
        var report=reports.findById(reportId).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Report not found."));
        var c=context.load(report.getProject().getId(),reportId,user,edit);
        var stored=sections.findAllByChapterReportId(reportId).stream().sorted(Comparator.comparing((ResearchReportSection s)->s.getChapter().getDisplayOrder()).thenComparingInt(ResearchReportSection::getDisplayOrder).thenComparing(ResearchReportSection::getId)).toList();
        if(request!=null&&stored.stream().noneMatch(s->s.getId().equals(request.sectionId())))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Section is outside this report.");
        var snapshots=new ArrayList<AcademicQualityEngine.Section>();
        for(var s:stored) {
            String body=s.getContentJson()!=null&&text.isValidDocumentJson(s.getContentJson())?text.plainTextFromDocumentJson(s.getContentJson()):Objects.toString(s.getContent(),"");
            if(request!=null&&s.getId().equals(request.sectionId())) {
                if(request.contentJson()!=null) {
                    if(!text.isValidDocumentJson(request.contentJson()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Draft content JSON is invalid.");
                    body=text.plainTextFromDocumentJson(request.contentJson());
                } else body=Objects.toString(request.content(),body);
            }
            var fingerprints=jdbc.queryForList("select fingerprint from academic_section_contexts where section_id=? and project_id=?",String.class,s.getId(),c.projectId());
            long citations=jdbc.queryForObject("select count(*) from research_report_citations where section_id=?",Long.class,s.getId());
            long traces=jdbc.queryForObject("select count(*) from research_report_citations where section_id=? and project_reference_id is not null and chunk_id is not null and length(trim(coalesce(supporting_text_snapshot,'')))>0",Long.class,s.getId());
            snapshots.add(new AcademicQualityEngine.Section(s.getId(),s.getParentSection()==null?null:s.getParentSection().getId(),s.getChapter().getId(),s.getHeading(),s.resolveSemanticPurpose(),body,s.isRequired(),s.getOrigin()==com.researchassistant.common.enums.ContentOrigin.AI_GENERATED,citations,traces,fingerprints.isEmpty()?null:fingerprints.getFirst()));
        }
        // Final Editor is a separate editable projection; validate its actual prose as well as canonical section nodes.
        var finalDocument=documentVersions.findFirstByReportIdOrderByVersionNumberDesc(reportId)
                .filter(v->v.getSourceReportRevisionNumber()==report.getRevisionNumber());
        String finalJson=candidateDocument==null?finalDocument.map(ReportDocumentVersion::getContentJson).orElse(""):candidateDocument;
        String fingerprint=context.fingerprint(c);
        String reviewFingerprint=AcademicContextService.hash(fingerprint+context.write(snapshots)+finalJson);
        var ignored=new HashSet<>(jdbc.queryForList("select issue_key from academic_quality_reviews where report_id=? and fingerprint=? and action='IGNORE'",String.class,reportId,reviewFingerprint));
        var assessed=new ArrayList<>(engine.assess(c,snapshots,fingerprint));
        assessed.addAll(lifecycle.assess(c,snapshots));
        var labelMap=artifactNumbering.computeDynamicLabelsForReport(reportId);
        var placed=new HashSet<UUID>();for(var node:stored)placed.addAll(AcademicArtifactChecks.placedEvidence(request!=null&&node.getId().equals(request.sectionId())&&request.contentJson()!=null?request.contentJson():node.getContentJson()));
        var registeredLabels=labelMap.entrySet().stream().filter(e->placed.contains(e.getKey())).map(Map.Entry::getValue).toList();
        for(var s:snapshots) {
            var original=stored.stream().filter(node->node.getId().equals(s.id())).findFirst().orElseThrow();
            String currentJson=request!=null&&s.id().equals(request.sectionId())&&request.contentJson()!=null?request.contentJson():original.getContentJson();
            for(String code:AcademicArtifactChecks.missing(s.text(),currentJson,registeredLabels))assessed.add(new AcademicQualityEngine.Issue(code+":"+s.id(),"ERROR",code,"Prose references an artifact absent from the document. Insert the artifact or correct the reference before finalization.",s.id(),List.of()));
            if(AcademicArtifactChecks.staleEvidenceStatement(s.text(),s.citations()))assessed.add(new AcademicQualityEngine.Issue("STALE_EVIDENCE_STATEMENT:"+s.id(),"WARNING","STALE_EVIDENCE_STATEMENT","This section says no evidence was supplied, but it contains source bindings. Review the statement against the final retrieved/cited context.",s.id(),List.of()));
        }
        if(!finalJson.isBlank()) {
            var finalPlaced=AcademicArtifactChecks.placedEvidence(finalJson);var finalLabels=labelMap.entrySet().stream().filter(e->finalPlaced.contains(e.getKey())).map(Map.Entry::getValue).toList();
            for(String code:AcademicArtifactChecks.missing(text.plainTextFromDocumentJson(finalJson),finalJson,finalLabels))assessed.add(new AcademicQualityEngine.Issue(code+":"+reportId,"ERROR",code,"Final Editor prose references an artifact absent from the canonical document.",reportId,List.of()));
            var finalSection=new AcademicQualityEngine.Section(reportId,null,null,"Final Editor",SectionSemanticPurpose.CUSTOM,
                    text.plainTextFromDocumentJson(finalJson),false,false,0,0,null);
            engine.assess(c,List.of(finalSection),fingerprint).stream().filter(i->Set.of("PROPOSAL_COMPLETED_WORK_CLAIM","UNSUPPORTED_COMPLETED_WORK_CLAIM","REPEATED_PARAGRAPH","UNBOUNDED_ABSENCE_CLAIM","INTERNAL_EVIDENCE_MARKER").contains(i.code())).forEach(assessed::add);
        }
        var used=new ArrayList<>(jdbc.queryForList("""
            select distinct p.id from research_report_citations u join research_report_sections s on s.id=u.section_id
            join research_report_chapters ch on ch.id=s.chapter_id join project_references p
            on (p.id=u.project_reference_id or (u.project_reference_id is null and p.reference_id=u.reference_id))
            where ch.report_id=? and p.project_id=?
            """,UUID.class,reportId,c.projectId()).stream().map(id->projectReferences.findById(id).orElseThrow()).toList());
        var editorReferenceIds=new LinkedHashSet<UUID>();
        if(!finalJson.isBlank())inspectBindings(finalJson,reportId,c.projectId(),editorReferenceIds,assessed);
        for(var s:stored) {
            String document=request!=null&&s.getId().equals(request.sectionId())&&request.contentJson()!=null?request.contentJson():s.getContentJson();
            inspectBindings(document,s.getId(),c.projectId(),editorReferenceIds,assessed);
        }
        for(UUID referenceId:editorReferenceIds) {
            var ref=projectReferences.findByProjectIdAndReferenceId(c.projectId(),referenceId)
                    .or(()->projectReferences.findById(referenceId).filter(link->link.getProject().getId().equals(c.projectId())))
                    .or(()->projectReferences.findByProjectIdAndAliasId(c.projectId(),referenceId)).orElse(null);
            if(ref==null||!ref.isAvailableForCitation()||!ref.getStatus().name().equals("ACTIVE")) {
                assessed.add(new AcademicQualityEngine.Issue("CITATION_SCOPE_INVALID:"+referenceId,"ERROR","CITATION_SCOPE_INVALID","An editor citation is not an active citation source in this project. Review its binding.",reportId,List.of()));
            } else if(used.stream().noneMatch(existing->existing.getId().equals(ref.getId())))used.add(ref);
        }
        for(var ref:used)if(!"RELEVANT".equals(ref.getRelevanceStatus()))assessed.add(new AcademicQualityEngine.Issue("SOURCE_RELEVANCE_REVIEW:"+ref.getId(),"EXCLUDED".equals(ref.getRelevanceStatus())?"ERROR":"WARNING","SOURCE_RELEVANCE_REVIEW","A cited source has uncertain or excluded project relevance. Bibliographic validity does not establish relevance; review its intended use.",ref.getReference().getId(),List.of()));
        for(var ref:used)if(!metadataAssessment.assess(ref).citationReady()||!citations.format(ref.getReference(),report.getCitationStyle(),com.researchassistant.reference.dto.ReferenceDtos.CitationContext.REFERENCE_LIST,1).metadataComplete())
            assessed.add(new AcademicQualityEngine.Issue("INCOMPLETE_CITED_REFERENCE_METADATA:"+ref.getId(),"ERROR","INCOMPLETE_CITED_REFERENCE_METADATA","A cited reference requires metadata review. Its research content and reference binding are retained.",ref.getReference().getId(),List.of()));
        for(int i=0;i<used.size();i++)for(int j=i+1;j<used.size();j++)if(!used.get(i).getReference().getId().equals(used.get(j).getReference().getId())&&duplicates.match(used.get(i).getReference(),used.get(j).getReference())!=null)
            assessed.add(new AcademicQualityEngine.Issue("DUPLICATE_BIBLIOGRAPHY_ENTRY:"+used.get(i).getId()+":"+used.get(j).getId(),"WARNING","DUPLICATE_BIBLIOGRAPHY_ENTRY","Two cited references may describe the same work. Review Check Duplicates and merge only after verifying identity; citation bindings will be preserved.",used.get(i).getReference().getId(),List.of(used.get(j).getReference().getId())));
        long wrongScope=jdbc.queryForObject("""
            select count(*) from research_report_citations u join research_report_sections s on s.id=u.section_id
            join research_report_chapters ch on ch.id=s.chapter_id left join project_references p on p.id=u.project_reference_id
            left join documents d on d.id=u.document_id where ch.report_id=? and
            (p.project_id<>? or p.status<>'ACTIVE' or p.available_for_citation=false or d.project_id<>?
             or (d.academic_role is not null and d.academic_role<>'RESEARCH_SOURCE'))
            """,Long.class,reportId,c.projectId(),c.projectId());
        if(wrongScope>0)assessed.add(new AcademicQualityEngine.Issue("CITATION_SCOPE_INVALID:"+reportId,"ERROR","CITATION_SCOPE_INVALID","A citation points outside the project or violates an explicit source restriction. Review its binding before finalization.",reportId,List.of()));
        long wrongIdentity=jdbc.queryForObject("""
            select count(*) from research_report_citations u join research_report_sections s on s.id=u.section_id
            join research_report_chapters ch on ch.id=s.chapter_id join project_references p on p.id=u.project_reference_id
            where ch.report_id=? and (p.reference_id is distinct from u.reference_id or
              (u.document_id is not null and not exists(select 1 from reference_source_links l
                where l.reference_id=p.reference_id and l.document_id=u.document_id
                  and (l.document_version_id is null or l.document_version_id=u.document_version_id))))
            """,Long.class,reportId);
        if(wrongIdentity>0)assessed.add(new AcademicQualityEngine.Issue("CITATION_SOURCE_IDENTITY_MISMATCH:"+reportId,"ERROR","CITATION_SOURCE_IDENTITY_MISMATCH","A citation's reference and source document/version do not describe the same bound work. Review the source binding; topical similarity cannot establish identity.",reportId,List.of()));
        var support=jdbc.query("select s.id,u.reference_id,u.claim_text,u.supporting_text_snapshot from research_report_citations u join research_report_sections s on s.id=u.section_id join research_report_chapters ch on ch.id=s.chapter_id where ch.report_id=?",(rs,n)->{var result=com.researchassistant.rag.citation.ClaimSupportValidator.assess(rs.getString(3),rs.getString(4));return new ClaimSupport(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getString(3),rs.getString(4),result.status().name(),result.reason());},reportId);
        for(var item:support)if(!item.status().equals("SUPPORTED"))assessed.add(new AcademicQualityEngine.Issue("CLAIM_SUPPORT_REVIEW:"+item.sectionId()+":"+item.referenceId(),"WARNING","CLAIM_SUPPORT_"+item.status(),item.reason(),item.sectionId(),item.referenceId()==null?List.of():List.of(item.referenceId())));
        var findings=assessed.stream().collect(java.util.stream.Collectors.toMap(AcademicQualityEngine.Issue::key,i->i,(a,b)->a,LinkedHashMap::new)).values().stream().map(i->new Finding(i.key(),i.severity(),i.code(),i.message(),i.artifactId(),i.relatedIds(),i.severity().equals("WARNING")&&ignored.contains(i.key()))).toList();
        return new View(reportId,c.documentType(),AcademicTypePolicies.resolve(c.workspaceType(),c.projectType()).name(),reviewFingerprint,findings,engine.mappings(c,snapshots),lifecycle.completeness(c,snapshots),support);
    }
    private void inspectBindings(String content,UUID artifact,UUID project,Set<UUID> references,List<AcademicQualityEngine.Issue> issues) {
        var bindings=documentBindings.inspect(content);references.addAll(bindings.references());
        for(var problem:bindings.problems())issues.add(new AcademicQualityEngine.Issue(problem.code()+":"+artifact,problem.code().equals("DUPLICATE_CITATION")?"WARNING":"ERROR",problem.code(),problem.message(),artifact,List.of()));
        for(UUID evidence:bindings.evidence())if(jdbc.queryForObject("select count(*) from project_evidence where id=? and project_id=?",Long.class,evidence,project)==0)
            issues.add(new AcademicQualityEngine.Issue("BROKEN_FIGURE_BINDING:"+artifact+":"+evidence,"ERROR","BROKEN_FIGURE_BINDING","A figure references missing evidence or evidence outside this project. Review the figure without substituting an unrelated artifact.",artifact,List.of()));
    }
    @Transactional
    public View review(UUID reportId,User user,ReviewRequest request) {
        var current=assess(reportId,user,null,true);
        if(!current.fingerprint().equals(request.fingerprint()))throw new ResponseStatusException(HttpStatus.CONFLICT,"Project/document context changed. Review the current findings again.");
        var issue=current.findings().stream().filter(f->f.key().equals(request.issueKey())).findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Quality issue is no longer present."));
        if(!issue.severity().equals("WARNING"))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Blocking integrity/template errors cannot be ignored.");
        if(!Set.of("IGNORE","REOPEN").contains(request.action()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Choose IGNORE or REOPEN.");
        var project=reports.findById(reportId).orElseThrow().getProject().getId();
        jdbc.update("""
                insert into academic_quality_reviews(id,project_id,report_id,issue_key,fingerprint,action,note,reviewed_by)
                values(?,?,?,?,?,?,?,?) on conflict(report_id,issue_key,fingerprint) do update set action=excluded.action,note=excluded.note,reviewed_by=excluded.reviewed_by,reviewed_at=now()
                """,UUID.randomUUID(),project,reportId,issue.key(),current.fingerprint(),request.action(),request.note(),user.getId());
        return assess(reportId,user,null,false);
    }
    @Transactional
    public void capture(UUID queryId,UUID projectId,UUID reportId,UUID sectionId,String fingerprint,String selected) {
        if(queryId==null)return;
        jdbc.update("""
            insert into academic_generation_contexts(query_id,project_id,report_id,section_id,fingerprint,selected_context)
            select q.id,?, ?, ?, ?, ? from rag_queries q join rag_conversations c on c.id=q.conversation_id
            where q.id=? and c.project_id=? on conflict(query_id) do nothing
            """,projectId,reportId,sectionId,fingerprint,selected,queryId,projectId);
    }
    @Transactional
    public void recordSaved(UUID sectionId,UUID queryId,UUID projectId) {
        jdbc.update("""
            insert into academic_section_contexts(section_id,project_id,query_id,fingerprint)
            select ?,project_id,query_id,fingerprint from academic_generation_contexts where query_id=? and project_id=?
            on conflict(section_id) do update set query_id=excluded.query_id,fingerprint=excluded.fingerprint,updated_at=now()
            """,sectionId,queryId,projectId);
    }
}
