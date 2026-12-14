package com.researchassistant.reference;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.reference.service.*;
import com.researchassistant.reference.dto.ReferenceDtos.*;
import com.researchassistant.reference.repository.*;
import com.researchassistant.project.service.*;
import com.researchassistant.project.dto.*;
import com.researchassistant.identity.dto.CreateUserRequest;
import com.researchassistant.identity.entity.User;
import com.researchassistant.identity.repository.UserRepository;
import com.researchassistant.identity.service.UserService;
import com.researchassistant.workspace.service.PersonalWorkspaceService;
import com.researchassistant.analysis.service.*;
import com.researchassistant.analysis.repository.ResearchReportRepository;
import com.researchassistant.rag.scope.*;
import com.researchassistant.retrieval.repository.DocumentRetrievalRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties={"app.security.jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "app.security.credentials.encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="})
@Transactional
class ReferenceMetadataIntegrationTests {
    @Autowired UserService users; @Autowired UserRepository userRepository;
    @Autowired PersonalWorkspaceService workspaces; @Autowired ResearchProjectService projects;
    @Autowired ReferenceLibraryService library; @Autowired ProjectReferenceLifecycleService lifecycle;
    @Autowired ProjectReferenceRepository links; @Autowired ReferenceEntryRepository entries;
    @Autowired AnalysisWorkflowService reports; @Autowired ReportDocumentCompiler compiler;
    @Autowired ResearchReportRepository reportRepository;
    @Autowired RetrievalScopeService scopes; @Autowired DocumentRetrievalRepository retrieval;
    @Autowired JdbcTemplate jdbc; @Autowired EntityManager entities;
    @Autowired com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService enrichment;
    @Autowired com.researchassistant.reference.metadata.ReferenceMetadataAssessmentService metadata;
    @Autowired com.researchassistant.reference.service.CitationFormattingService formatter;
    final ObjectMapper json=new ObjectMapper().findAndRegisterModules();
    User user; UUID workspace,a,b;
    @BeforeEach void setup() throws Exception {
        var u=users.createUser(new CreateUserRequest("references-"+UUID.randomUUID()+"@example.test","Password@123","References","Fixture","en"));
        user=userRepository.findById(u.id()).orElseThrow();workspace=workspaces.ensurePersonalWorkspace(user).getId();
        com.researchassistant.subscription.SubscriptionTestAccess.grantResearcher(jdbc, workspace);
        a=project("Reference isolation A");b=project("Reference isolation B");
    }
    UUID project(String title) throws Exception { return projects.createProject(workspace,user,json.readValue(json.writeValueAsString(Map.of("title",title)),CreateResearchProjectRequest.class)).id(); }
    ReferenceResponse ref(UUID project,String title,String doi,String author) throws Exception {
        Map<String,Object> payload=new LinkedHashMap<>();payload.put("type","REPORT");payload.put("title",title);payload.put("publicationYear",2024);
        payload.put("metadataStatus","PARTIAL");if(doi!=null)payload.put("doi",doi);
        if(author!=null)payload.put("authors",List.of(Map.of("familyName",author,"givenName","Ama","role","AUTHOR")));
        return library.create(project,user,json.readValue(json.writeValueAsString(payload),CreateReferenceRequest.class));
    }
    UUID[] source(UUID project,int number) {
        UUID document=UUID.randomUUID(),version=UUID.randomUUID(),page=UUID.randomUUID(),chunk=UUID.randomUUID();
        jdbc.update("insert into documents(id,project_id,document_number,document_code,title,type,status,created_by) values(?,?,?,?,'Reference source','PDF','READY',?)",document,project,number,"DOC-00"+number,user.getId());
        jdbc.update("insert into document_versions(id,document_id,version_number,original_filename,storage_key,mime_type,file_size_bytes,checksum_sha256,status,uploaded_by,uploaded_at) values(?,?,1,'source.pdf',?,'application/pdf',8,?,'READY',?,now())",version,document,"fixture/"+version,"a".repeat(64),user.getId());
        jdbc.update("insert into document_pages(id,document_version_id,page_number,text_content,character_count,content_checksum_sha256) values(?,?,1,'Reference evidence',18,?)",page,version,"a".repeat(64));
        jdbc.update("insert into document_chunks(id,document_version_id,page_id,chunk_number,text_content,character_start,character_end,character_count,content_checksum_sha256,semantic_type) values(?,?,?,1,'Reference evidence',0,18,18,?,'BODY')",chunk,version,page,"a".repeat(64));
        jdbc.update("update documents set current_version_id=? where id=?",version,document);
        return new UUID[]{document,version,chunk};
    }

    ReferenceResponse poorReference() throws Exception {
        var r=library.create(a,user,json.readValue("{\"type\":\"REPORT\",\"title\":\"Agricultural and Food Marketing Management\",\"origin\":\"IMPORTED\",\"publicationYear\":2006,\"authors\":[{\"familyName\":\"AGRICULTURAL\",\"role\":\"AUTHOR\"}]}",CreateReferenceRequest.class));
        entities.flush();var s=source(a,1);
        jdbc.update("insert into reference_source_links(id,reference_id,document_id,document_version_id,type) values(?,?,?,?,'FULL_TEXT')",UUID.randomUUID(),r.id(),s[0],s[1]);
        return r;
    }
    final String ris="TY  - RPRT\nTI  - Agricultural and Food Marketing Management\nAU  - Mensah, Ama\nPY  - 2024\nPB  - Research Press\nDO  - 10.1000/metadata\nER  - ";
    @Test void researchReadySourceSurvivesInvalidCitationMetadataAndRisRepairsSameBinding() throws Exception {
        var r=poorReference();var before=library.get(r.projectReferenceId(),user);
        assertThat(before.researchStatus()).isEqualTo("READY_FOR_RESEARCH");assertThat(before.citationReady()).isFalse();assertThat(before.citationStatus().name()).isEqualTo("INVALID");
        assertThat(scopes.resolve(user,a,RetrievalScopeType.PROJECT_ALL_DOCUMENTS,Set.of()).authorizedDocumentIds()).hasSize(1);
        var report=reports.ensureReportInitialized(a,user);entities.flush();
        UUID section=jdbc.queryForObject("select s.id from research_report_sections s join research_report_chapters ch on ch.id=s.chapter_id where ch.report_id=? and s.type='BACKGROUND' limit 1",UUID.class,report.id());
        UUID document=jdbc.queryForObject("select id from documents where project_id=?",UUID.class,a);
        UUID version=jdbc.queryForObject("select current_version_id from documents where id=?",UUID.class,document);
        UUID chunk=jdbc.queryForObject("select id from document_chunks where document_version_id=?",UUID.class,version);
        UUID usage=UUID.randomUUID();
        jdbc.update("insert into research_report_citations(id,section_id,document_id,document_version_id,chunk_id,document_code,citation_ordinal,supporting_text_snapshot,claim_text,reference_id,project_reference_id) values(?,?,?,?,?,'DOC-001',1,'Reference evidence','Supported claim',?,?)",usage,section,document,version,chunk,r.id(),r.projectReferenceId());
        String paragraph="Supported claim [[citation:"+r.id()+"]].";
        jdbc.update("update research_report_sections set content=?,plain_text=? where id=?",paragraph,paragraph,section);entities.flush();entities.clear();
        assertThat(reports.validateReport(report.id(),user).errors()).anyMatch(e->e.code().equals("INCOMPLETE_CITED_REFERENCE_METADATA"));
        var p=enrichment.preview(r.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.PreviewRequest("RIS",null,ris,null));
        assertThat(library.get(r.projectReferenceId(),user).citationReady()).isFalse();
        var result=enrichment.apply(r.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.ApplyRequest(p.proposalId(),p.changes().stream().map(c->c.field()).toList(),false,true));
        assertThat(result.projectReferenceId()).isEqualTo(r.projectReferenceId());assertThat(result.assessment().citationReady()).isTrue();
        assertThat(jdbc.queryForObject("select project_reference_id from research_report_citations where id=?",UUID.class,usage)).isEqualTo(r.projectReferenceId());
        assertThat(reports.validateReport(report.id(),user).errors()).noneMatch(e->e.code().equals("INCOMPLETE_CITED_REFERENCE_METADATA"));
        var compiled=compiler.compile(reportRepository.findById(report.id()).orElseThrow());
        assertThat(compiled.referenceCount()).isOne();assertThat(compiled.plainText()).contains("Mensah").doesNotContain("AGRICULTURAL", "Citation metadata needs review");
        var snapshot=new com.researchassistant.analysis.entity.ReportDocumentVersion();snapshot.setReport(reportRepository.findById(report.id()).orElseThrow());snapshot.setContentJson(compiled.contentJson());
        String original=snapshot.getContentJson();
        library.update(r.projectReferenceId(),user,json.readValue("{\"title\":\"Agricultural and Food Marketing Management: Revised Edition\"}",UpdateReferenceRequest.class));
        String projected=compiler.refreshWorkingDocumentMetadata(snapshot);
        assertThat(projected).contains("Agricultural and Food Marketing Management: Revised Edition");assertThat(snapshot.getContentJson()).isEqualTo(original);
        assertThat(library.counts(a,user).total()).isOne();assertThat(library.counts(b,user).total()).isZero();
        assertThat(library.get(r.projectReferenceId(),user).researchStatus()).isEqualTo("READY_FOR_RESEARCH");
        assertThat(jdbc.queryForObject("select count(*) from document_chunks c join document_versions v on v.id=c.document_version_id join documents d on d.id=v.document_id where d.project_id=?",Long.class,a)).isOne();
        assertThat(library.get(r.projectReferenceId(),user).metadataProvenance().get("authors")).endsWith("RIS");
        for(var style:List.of(com.researchassistant.analysis.entity.CitationStyle.APA_7,com.researchassistant.analysis.entity.CitationStyle.HARVARD,com.researchassistant.analysis.entity.CitationStyle.IEEE)) {
            var formatted=formatter.format(entries.findById(r.id()).orElseThrow(),style,CitationContext.REFERENCE_LIST,1);
            assertThat(formatted.metadataComplete()).isTrue();assertThat(formatted.text()).contains("Mensah").doesNotContain("AGRICULTURAL");
        }
        assertThatThrownBy(()->enrichment.apply(r.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.ApplyRequest(p.proposalId(),List.of("title"),false,true))).hasMessageContaining("already applied");
    }
    @Test void importsEnrichOneReferenceAndPreserveManualValuesUnlessExplicitlyReplaced() throws Exception {
        var r=ref(a,"Agricultural and Food Marketing Management: User Confirmed Edition",null,"Mensah");
        for(var input:List.of(new String[]{"RIS",ris},new String[]{"BIBTEX","@techreport{x, title={Agricultural and Food Marketing Management: Imported Edition}, author={Mensah, Ama}, year={2024}, publisher={Research Press}}"},new String[]{"ENDNOTE_TAGGED","%0 Report\n%T Agricultural and Food Marketing Management: Imported Edition\n%A Mensah, Ama\n%D 2024"},new String[]{"ENDNOTE_XML","<xml><records><record><titles><title>Agricultural and Food Marketing Management: Imported Edition</title></titles><contributors><authors><author>Mensah, Ama</author></authors></contributors><dates><year>2024</year></dates></record></records></xml>"})) {
            var p=enrichment.preview(r.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.PreviewRequest(input[0],null,input[1],null));
            assertThat(p.changes()).anyMatch(c->c.field().equals("title")&&c.protectedValue());
            assertThatThrownBy(()->enrichment.apply(r.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.ApplyRequest(p.proposalId(),List.of("title"),false,true))).hasMessageContaining("stronger");
        }
        assertThat(library.counts(a,user).total()).isOne();assertThat(library.get(r.projectReferenceId(),user).title()).isEqualTo("Agricultural and Food Marketing Management: User Confirmed Edition");
    }
    @Test void selectedFieldsAndStalePreviewProtectionDoNotChangeOtherValues() throws Exception {
        var r=poorReference();var p=enrichment.preview(r.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.PreviewRequest("SOURCE_URL",null,null,"https://example.org/paper"));
        var result=enrichment.apply(r.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.ApplyRequest(p.proposalId(),List.of("url"),false,false));
        assertThat(result.assessment().citationReady()).isFalse();assertThat(library.get(r.projectReferenceId(),user).url()).isEqualTo("https://example.org/paper");
        var stale=enrichment.preview(r.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.PreviewRequest("RIS",null,ris,null));
        library.update(r.projectReferenceId(),user,json.readValue("{\"title\":\"Manual corrected title\"}",UpdateReferenceRequest.class));entities.flush();
        assertThatThrownBy(()->enrichment.apply(r.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.ApplyRequest(stale.proposalId(),List.of("authors"),false,true))).hasMessageContaining("changed since");
    }
    @Test void enrichmentCopiesSharedCanonicalMetadataWithoutChangingOtherProjects() throws Exception {
        var r=poorReference();UUID other=UUID.randomUUID();entities.flush();
        jdbc.update("insert into project_references(id,project_id,reference_id,citation_key,status,added_by) values(?,?,?,'shared','ACTIVE',?)",other,b,r.id(),user.getId());entities.clear();
        var p=enrichment.preview(r.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.PreviewRequest("RIS",null,ris,null));
        enrichment.apply(r.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.ApplyRequest(p.proposalId(),p.changes().stream().map(c->c.field()).toList(),false,true));entities.flush();entities.clear();
        var corrected=library.get(r.projectReferenceId(),user);var untouched=library.get(other,user);
        assertThat(corrected.projectReferenceId()).isEqualTo(r.projectReferenceId());assertThat(corrected.id()).isNotEqualTo(untouched.id());
        assertThat(corrected.citationReady()).isTrue();assertThat(untouched.citationReady()).isFalse();assertThat(untouched.metadataIssues()).isNotEmpty();
        assertThat(library.counts(a,user).total()).isOne();assertThat(library.counts(b,user).total()).isOne();
    }
    @Test void bibtexAndBothEndnoteFormatsCanRepairMetadataWithoutCreatingAnotherReference() throws Exception {
        for(var input:List.of(new String[]{"BIBTEX","@techreport{x, title={Research methods}, author={Mensah, Ama}, year={2024}, publisher={Research Press}}"},new String[]{"ENDNOTE_TAGGED","%0 Report\n%T Research methods\n%A Mensah, Ama\n%D 2024"},new String[]{"ENDNOTE_XML","<xml><records><record><ref-type name=\"Report\">27</ref-type><titles><title>Research methods</title></titles><contributors><authors><author>Mensah, Ama</author></authors></contributors><dates><year>2024</year></dates></record></records></xml>"})) {
            UUID project=project("Metadata "+input[0]);
            var r=library.create(project,user,json.readValue("{\"type\":\"REPORT\",\"title\":\"Research methods\",\"origin\":\"IMPORTED\"}",CreateReferenceRequest.class));
            var p=enrichment.preview(r.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.PreviewRequest(input[0],null,input[1],null));
            enrichment.apply(r.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.ApplyRequest(p.proposalId(),p.changes().stream().map(c->c.field()).toList(),false,true));
            assertThat(library.get(r.projectReferenceId(),user).citationReady()).as(input[0]).isTrue();assertThat(library.counts(project,user).total()).isOne();
        }
    }


    @Autowired com.researchassistant.document.metadata.BibliographicMetadataExtractionService extraction;
    @Autowired com.researchassistant.document.repository.DocumentVersionRepository versions;
    @Autowired com.researchassistant.reference.metadata.ReferenceMetadataHistory history;

    @Test void doc007LiveContentAndCorrectedBibtexUseSameIdentityAndRetainBindings() throws Exception {
        // Acceptance data is selected only here, never in production identity/extraction code.
        var actual=jdbc.queryForList("select d.current_version_id from documents d where d.document_code='DOC-007' and exists(select 1 from document_pages p where p.document_version_id=d.current_version_id and p.text_content like 'Empowering Agriculture:%')",UUID.class);
        var correctedText=new String(getClass().getResourceAsStream("/metadata/doc007-corrected.bib").readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
        var parsed=new ReferenceInteroperabilityService(new ReferenceNormalizationService()).parse(com.researchassistant.reference.entity.ReferenceImportFormat.BIBTEX,correctedText).getFirst();
        // Check the real stored PDF when available; the disposable regression below also runs on a fresh database.
        for(UUID version:actual){
            var live=extraction.extractOnly(versions.findById(version).orElseThrow());
            assertThat(new ReferenceNormalizationService().normalizeTitle(live.title())).isEqualTo(new ReferenceNormalizationService().normalizeTitle(parsed.title()));assertThat(live.doi()).isNull();
            assertThat(com.researchassistant.reference.metadata.CitationMetadata.parseAuthors(live.authors())).hasSize(4);
        }
        var source=source(a,1);var excerpt=new String(getClass().getResourceAsStream("/metadata/doc007-front-and-cited-excerpt.txt").readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
        jdbc.update("update document_pages set text_content=? where document_version_id=?",excerpt,source[1]);
        String wrongDoi=extraction.doiCandidates(versions.findById(source[1]).orElseThrow()).getFirst().doi();
        var ref=library.create(a,user,json.readValue(json.writeValueAsString(Map.of("type","REPORT","title",parsed.title().substring(0,parsed.title().indexOf(" E commerce")),"publicationYear",2024,"doi",wrongDoi,"origin","IMPORTED","authors",List.of(Map.of("familyName","Karthick","givenName","J","role","AUTHOR")))),CreateReferenceRequest.class));
        entities.flush();
        var entry=entries.findById(ref.id()).orElseThrow();entry.setMetadataSource("PDF_EXTRACTION");
        jdbc.update("update reference_metadata_fields set source='PDF_EXTRACTION',confirmed_by=null where reference_id=?",ref.id());
        jdbc.update("insert into reference_source_links(id,reference_id,document_id,document_version_id,type) values(?,?,?,?,'FULL_TEXT')",UUID.randomUUID(),ref.id(),source[0],source[1]);
        entities.flush();
        entry.setDoi(wrongDoi);entry.setNormalizedDoi(wrongDoi);entities.flush(); // reproduce a stored legacy extraction error
        var remove=enrichment.preview(ref.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.PreviewRequest("REMOVE_DOI",null,null,null));
        enrichment.apply(ref.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.ApplyRequest(remove.proposalId(),List.of("doi"),true,false));
        var candidate=enrichment.preview(ref.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.PreviewRequest("BIBTEX",null,correctedText,null));
        assertThat(candidate.identityRelationship()).isEqualTo("SAME_PUBLICATION");
        enrichment.apply(ref.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.ApplyRequest(candidate.proposalId(),candidate.changes().stream().map(c->c.field()).toList(),true,true));
        entities.flush();entities.clear();
        var corrected=library.get(ref.projectReferenceId(),user);
        assertThat(corrected.title()).isEqualTo(parsed.title());assertThat(corrected.doi()).isNull();assertThat(corrected.citationReady()).isTrue();
        assertThat(corrected.projectReferenceId()).isEqualTo(ref.projectReferenceId());assertThat(corrected.id()).isEqualTo(ref.id());
        assertThat(jdbc.queryForObject("select reference_id from reference_source_links where document_id=?",UUID.class,source[0])).isEqualTo(ref.id());
        assertThat(history.rejected(links.findById(ref.projectReferenceId()).orElseThrow(),wrongDoi)).isTrue();
        var rescan=enrichment.preview(ref.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.PreviewRequest("PDF_RESCAN",null,null,null));
        assertThat(rescan.proposed().doi()).isNull();
        assertThat(jdbc.queryForObject("select count(*) from reference_metadata_corrections where project_reference_id=? and actor_id=? and field_name='doi' and new_value='null'",Long.class,ref.projectReferenceId(),user.getId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("select value_json from reference_metadata_fields where reference_id=? and field_name='title'",String.class,ref.id())).contains(parsed.title());
    }

    @Test void explicitDoiRemovalIsAuditedAndDoesNotRequireRemovingPublicationIdentity() throws Exception {
        var ref=ref(a,"Evaluation of community transport access","10.1234/rejected","Mensah");entities.flush();
        var legacy=entries.findById(ref.id()).orElseThrow();legacy.setDoi("10.1234/rejected");legacy.setNormalizedDoi("10.1234/rejected");entities.flush();
        var preview=enrichment.preview(ref.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.PreviewRequest("REMOVE_DOI",null,null,null));
        assertThat(preview.changes()).extracting(c->c.field()).containsExactly("doi");
        enrichment.apply(ref.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.ApplyRequest(preview.proposalId(),List.of("doi"),false,false));
        entities.flush();entities.clear();
        var link=links.findById(ref.projectReferenceId()).orElseThrow();
        assertThat(link.getReference().getDoi()).isNull();assertThat(link.getReference().getNormalizedDoi()).isNull();
        assertThat(history.rejected(link,"10.1234/rejected")).isTrue();assertThat(library.get(link.getId(),user).citationReady()).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from reference_metadata_corrections where project_reference_id=? and user_confirmed=true",Long.class,link.getId())).isEqualTo(1);
    }

    @Test void differentPublicationImportCannotConvertAConfirmedReference() throws Exception {
        var ref=ref(a,"Evaluation of community transport access",null,"Mensah");entities.flush();
        assertThatThrownBy(()->enrichment.preview(ref.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.PreviewRequest("BIBTEX",null,"@techreport{x,title={Marine biodiversity measurements},author={Jones, Anna},year={2011}}",null))).hasMessageContaining("REFERENCE_IDENTITY_MISMATCH");
        assertThat(library.get(ref.projectReferenceId(),user).title()).isEqualTo(ref.title());
    }

    @Test void newUnresolvedDoiIsPendingEvidenceAndNeverCanonical() throws Exception {
        var ref=ref(a,"Evaluation of community transport access","10.1234/unverified","Mensah");entities.flush();
        assertThat(ref.doi()).isNull();
        var link=links.findById(ref.projectReferenceId()).orElseThrow();
        assertThat(history.doiStatus(link)).isEqualTo("DOI_PENDING");
        assertThat(jdbc.queryForObject("select count(*) from reference_doi_candidates where project_reference_id=? and doi='10.1234/unverified' and status='DOI_PENDING'",Long.class,link.getId())).isEqualTo(1);
    }
    @Test void importedUnresolvedDoiRemainsPendingWhileConfirmedFieldsCanRepairLowConfidenceData() throws Exception {
        var ref=poorReference();
        var preview=enrichment.preview(ref.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.PreviewRequest("RIS",null,ris,null));
        assertThat(preview.identityRelationship()).isEqualTo("PROBABLE_MATCH");
        enrichment.apply(ref.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.ApplyRequest(preview.proposalId(),preview.changes().stream().map(c->c.field()).toList(),true,true));
        entities.flush();
        var corrected=library.get(ref.projectReferenceId(),user);
        assertThat(corrected.doi()).isNull();assertThat(corrected.citationReady()).isTrue();
        assertThat(history.doiStatus(links.findById(ref.projectReferenceId()).orElseThrow())).isEqualTo("DOI_PENDING");
    }

    @Test void malformedDoiIsInvalidCandidateRatherThanCanonical() throws Exception {
        var ref=ref(a,"Evaluation of community transport access","not-a-doi","Mensah");entities.flush();
        assertThat(ref.doi()).isNull();
        assertThat(history.doiStatus(links.findById(ref.projectReferenceId()).orElseThrow())).isEqualTo("DOI_INVALID");
    }

    @Autowired org.springframework.transaction.PlatformTransactionManager transactionManager;
    @Autowired ProjectPurgeService projectPurge;
    @Test @Transactional(propagation=org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void correctedMetadataCommitsAndSurvivesFreshReadsWhileFailedIdentityChangeRollsBack() throws Exception {
        var tx=new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        try {
            String content=new String(getClass().getResourceAsStream("/metadata/doc007-corrected.bib").readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
            var parsed=new ReferenceInteroperabilityService(new ReferenceNormalizationService()).parse(com.researchassistant.reference.entity.ReferenceImportFormat.BIBTEX,content).getFirst();
            var ref=library.create(a,user,json.readValue(json.writeValueAsString(Map.of("type","REPORT","title",parsed.title(),"publicationYear",2024,"origin","IMPORTED","authors",List.of(Map.of("familyName","Karthick","givenName","J","role","AUTHOR")))),CreateReferenceRequest.class));
            UUID[] ids=tx.execute(status->{
                var source=source(a,1);
                try {
                    String excerpt=new String(getClass().getResourceAsStream("/metadata/doc007-front-and-cited-excerpt.txt").readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
                    jdbc.update("update document_pages set text_content=? where document_version_id=?",excerpt,source[1]);
                }catch(Exception e){throw new IllegalStateException(e);}
                jdbc.update("insert into reference_source_links(id,reference_id,document_id,document_version_id,type) values(?,?,?,?,'FULL_TEXT')",UUID.randomUUID(),ref.id(),source[0],source[1]);
                return source;
            });
            var preview=enrichment.preview(ref.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.PreviewRequest("BIBTEX",null,content,null));
            enrichment.apply(ref.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.ApplyRequest(preview.proposalId(),preview.changes().stream().map(c->c.field()).toList(),true,true));
            var committed=library.get(ref.projectReferenceId(),user);
            assertThat(committed.title()).isEqualTo(parsed.title());assertThat(committed.citationReady()).isTrue();
            assertThat(committed.id()).isEqualTo(ref.id());assertThat(committed.projectReferenceId()).isEqualTo(ref.projectReferenceId());
            assertThat(jdbc.queryForObject("select reference_id from reference_source_links where document_id=?",UUID.class,ids[0])).isEqualTo(ref.id());
            long corrections=jdbc.queryForObject("select count(*) from reference_metadata_corrections where project_reference_id=?",Long.class,ref.projectReferenceId());
            assertThat(corrections).isGreaterThan(0);
            assertThatThrownBy(()->enrichment.preview(ref.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.PreviewRequest("BIBTEX",null,"@techreport{x,title={Marine biodiversity measurements},author={Jones, Anna},year={2011}}",null))).hasMessageContaining("REFERENCE_IDENTITY_MISMATCH");
            assertThat(library.get(ref.projectReferenceId(),user).title()).isEqualTo(parsed.title());
            assertThat(jdbc.queryForObject("select count(*) from reference_metadata_corrections where project_reference_id=?",Long.class,ref.projectReferenceId())).isEqualTo(corrections);
        } finally {
            for(UUID id:List.of(a,b))if(jdbc.queryForObject("select count(*) from research_projects where id=?",Long.class,id)>0){projects.trashProject(id,user);projectPurge.purge(id,user,"DELETE");}
        }
    }

    @Test void removingDoiAlsoRemovesItsResolverUrlButKeepsThePublication() throws Exception {
        var ref=ref(a,"Evaluation of community transport access",null,"Mensah");
        var stored=entries.findById(ref.id()).orElseThrow();stored.setDoi("10.1234/rejected");stored.setNormalizedDoi(stored.getDoi());stored.setUrl("https://doi.org/10.1234/rejected?tracking=example");entities.flush();
        var preview=enrichment.preview(ref.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.PreviewRequest("REMOVE_DOI",null,null,null));
        assertThat(preview.changes()).extracting(c->c.field()).containsExactlyInAnyOrder("doi","url");
        enrichment.apply(ref.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.ApplyRequest(preview.proposalId(),List.of("doi"),false,false));
        assertThat(stored.getDoi()).isNull();assertThat(stored.getUrl()).isNull();
        assertThat(library.get(ref.projectReferenceId(),user).citationReady()).isTrue();
    }
    @Test void resubmittingVerifiedDoiDoesNotDowngradeItWhenProvidersAreUnavailable() throws Exception {
        var ref=ref(a,"Evaluation of community transport access",null,"Mensah");
        var stored=entries.findById(ref.id()).orElseThrow();stored.setDoi("10.1234/established");stored.setNormalizedDoi(stored.getDoi());
        metadata.record(stored.getId(),List.of("doi"),"DOI:FIXTURE",user.getId());entities.flush();
        library.update(ref.projectReferenceId(),user,json.readValue("{\"title\":\"Evaluation of community transport access\",\"doi\":\"10.1234/established\"}",UpdateReferenceRequest.class));
        assertThat(stored.getDoi()).isEqualTo("10.1234/established");
        assertThat(history.doiStatus(links.findById(ref.projectReferenceId()).orElseThrow())).isEqualTo("DOI_VERIFIED");
        var preview=enrichment.preview(ref.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.PreviewRequest("BIBTEX",null,"@techreport{x,title={Evaluation of community transport access},author={Mensah, Ama},year={2024},doi={10.1234/established}}",null));
        enrichment.apply(ref.projectReferenceId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.ApplyRequest(preview.proposalId(),preview.changes().stream().map(c->c.field()).toList(),true,true));
        assertThat(stored.getDoi()).isEqualTo("10.1234/established");
        assertThat(history.doiStatus(links.findById(ref.projectReferenceId()).orElseThrow())).isEqualTo("DOI_VERIFIED");
    }
    @Test void automaticProvenanceDoesNotVerifyFieldsOmittedByProvider() throws Exception {
        var r=ref(a,"Community transport access evaluation",null,"Mensah");
        var link=links.findById(r.projectReferenceId()).orElseThrow();var entry=link.getReference();
        jdbc.update("delete from reference_metadata_fields where reference_id=?",entry.getId());
        entry.setMetadataSource("DOI:Crossref");metadata.seedExtracted(entry);
        history.observation(link,"title",entry.getTitle(),"DOI:Crossref",.98);
        history.observation(link,"publisher","Local publisher candidate","PDF_FRONT_MATTER",.6);
        assertThat(metadata.provenance(entry.getId())).containsEntry("title","DOI:Crossref").containsEntry("publisher","PDF_FRONT_MATTER");
        assertThat(jdbc.queryForObject("select verification_state from reference_metadata_fields where reference_id=? and field_name='title'",String.class,entry.getId())).isEqualTo("VERIFIED");
        assertThat(jdbc.queryForObject("select verification_state from reference_metadata_fields where reference_id=? and field_name='publisher'",String.class,entry.getId())).isEqualTo("UNVERIFIED");
    }

}
