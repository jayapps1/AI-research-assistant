package com.researchassistant.evidence.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.common.storage.*;
import com.researchassistant.evidence.repository.ProjectEvidenceRepository;
import com.researchassistant.evidence.entity.*;
import com.researchassistant.identity.entity.User;
import com.researchassistant.project.service.ProjectAuthorizationService;
import com.researchassistant.analysis.repository.ResearchReportSectionRepository;
import com.researchassistant.analysis.entity.ResearchReportSection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.*;
import java.net.InetAddress;
import java.time.Instant;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class VisualReferenceSecurityTests {
    @ParameterizedTest
    @ValueSource(strings={"http://127.0.0.1/image.png","https://127.0.0.1/image.png","https://localhost/image.png","https://[::1]/image.png","https://10.0.0.1/x","https://172.16.0.1/x","https://192.168.1.1/x","https://169.254.169.254/latest/meta-data","https://100.64.0.1/x","file:///x","ftp://example.com/x","https://user:pass@example.com/x","https://[fc00::1]/x","https://[fe80::1]/x"})
    void blocksUnsafeDestinationsBeforeConnecting(String url) {
        assertThatThrownBy(()->SafeRemoteImageImporter.validateUrl(url)).isInstanceOfSatisfying(VisualReferenceException.class,e->assertThat(e.getCode()).isEqualTo("REMOTE_IMAGE_BLOCKED"));
    }
    @Test void connectionTimeAddressPolicyBlocksRebinding() throws Exception {
        assertThatCode(()->SafeRemoteImageImporter.validateAddress(InetAddress.getByName("8.8.8.8"))).doesNotThrowAnyException();
        assertThatThrownBy(()->SafeRemoteImageImporter.validateAddress(InetAddress.getByName("10.2.3.4"))).isInstanceOf(VisualReferenceException.class);
    }
    @Test void contentSniffingRejectsMislabelledHtmlAndActiveSvg() {
        assertThatThrownBy(()->ReferenceImagePolicy.validate("<html>not image</html>".getBytes(),"image/png")).isInstanceOf(VisualReferenceException.class);
        assertThatThrownBy(()->ReferenceImagePolicy.validate("<svg xmlns='http://www.w3.org/2000/svg'><script>alert(1)</script></svg>".getBytes(),"image/svg+xml")).isInstanceOf(VisualReferenceException.class);
        assertThatThrownBy(()->ReferenceImagePolicy.validate(new byte[ReferenceImagePolicy.MAX_BYTES+1],"image/png")).isInstanceOf(VisualReferenceException.class);
        assertThatCode(()->ReferenceImagePolicy.validate("<svg xmlns='http://www.w3.org/2000/svg'><rect width='20' height='20'/></svg>".getBytes(),"image/svg+xml")).doesNotThrowAnyException();
    }
    private final JdbcTemplate jdbc=mock(JdbcTemplate.class);
    private final ProjectAuthorizationService auth=mock(ProjectAuthorizationService.class);
    private final ResearchReportSectionRepository sections=mock(ResearchReportSectionRepository.class);
    private final ProjectEvidenceRepository evidence=mock(ProjectEvidenceRepository.class);
    private final ObjectStorageService storage=mock(ObjectStorageService.class);
    private final StorageObjectMetadataService objects=mock(StorageObjectMetadataService.class);
    private final ProjectImageAnalysisService analysis=mock(ProjectImageAnalysisService.class);
    private final User user=mock(User.class);
    private final UUID project=UUID.randomUUID(),section=UUID.randomUUID(),id=UUID.randomUUID(),userId=UUID.randomUUID();
    private TemporaryVisualReferenceService service(){when(user.getId()).thenReturn(userId);return new TemporaryVisualReferenceService(jdbc,auth,sections,evidence,storage,objects,analysis,new ObjectMapper());}
    private Map<String,Object> row(Instant expiry){var row=new HashMap<String,Object>();row.put("expires_at",java.sql.Timestamp.from(expiry));row.put("target_section_id",section);row.put("source_type","TEMP_UPLOAD");row.put("original_filename","reference.png");row.put("mime_type","image/png");row.put("analysis_status","COMPLETED");row.put("analysis_json","{\"components\":[\"Visible component\"]}");return row;}
    private void target(){var target=mock(ResearchReportSection.class,RETURNS_DEEP_STUBS);when(target.getId()).thenReturn(section);when(target.getChapter().getReport().getProject().getId()).thenReturn(project);when(sections.findWithChapterReportProjectById(section)).thenReturn(Optional.of(target));}
    @Test void foreignProjectOrOwnerUuidCannotResolve() {
        var service=service();when(jdbc.queryForList("select * from temporary_visual_references where id=? and project_id=? and created_by=?",id,project,userId)).thenReturn(List.of());
        assertThatThrownBy(()->service.get(project,id,user)).isInstanceOf(VisualReferenceException.class);
        verifyNoInteractions(storage,analysis);
    }
    @Test void foreignEvidenceRejectedEvenWhenUuidKnown() {
        var service=service();target();var foreign=mock(ProjectEvidence.class,RETURNS_DEEP_STUBS);when(foreign.getProject().getId()).thenReturn(UUID.randomUUID());when(evidence.findById(id)).thenReturn(Optional.of(foreign));
        assertThatThrownBy(()->service.selectEvidence(project,section,id,user)).isInstanceOf(VisualReferenceException.class);verifyNoInteractions(storage);
    }
    @Test void expiredReferenceRejected() {
        var service=service();when(jdbc.queryForList("select * from temporary_visual_references where id=? and project_id=? and created_by=?",id,project,userId)).thenReturn(List.of(row(Instant.now().minusSeconds(1))));
        assertThatThrownBy(()->service.get(project,id,user)).isInstanceOfSatisfying(VisualReferenceException.class,e->assertThat(e.getCode()).isEqualTo("TEMP_VISUAL_REFERENCE_EXPIRED"));
    }
    @Test void completedAnalysisIsReusedAndPromptClearlyBoundsAuthority()throws Exception {
        var service=service();target();when(jdbc.queryForList("select * from temporary_visual_references where id=? and project_id=? and created_by=?",id,project,userId)).thenReturn(List.of(row(Instant.now().plusSeconds(60))));
        assertThat(service.analyze(project,id,user).analysisStatus()).isEqualTo("COMPLETED");verifyNoInteractions(analysis,storage);
        assertThat(service.promptContext(project,section,List.of(id),user)).contains("TEMPORARY VISUAL REFERENCE","Not automatically permanent project evidence","Visible component");
        assertThat(service.artifactConcepts(project,section,List.of(id),user)).containsExactly("Visible component");
    }
    @Test void genericStorageDownloadCannotBypassTemporaryReferenceOwnershipOrExpiry() {
        var repo=mock(StorageObjectRepository.class);var object=new StorageObjectEntity();object.setStorageKey("projects/any/temporary-visuals/owner/id/image");
        when(repo.findById(id)).thenReturn(Optional.of(object));
        var downloads=new StorageObjectDownloadService(repo,storage,auth,mock(com.researchassistant.workspace.service.WorkspaceAuthorizationService.class));
        assertThatThrownBy(()->downloads.download(id,user)).isInstanceOf(com.researchassistant.common.exception.ResourceNotFoundException.class);verifyNoInteractions(storage);
    }
    @Test void cleanupNeverDeletesPersistentEvidenceStorage() {
        var service=service();when(jdbc.queryForList("select id,storage_key,storage_object_id from temporary_visual_references where expires_at<=now() limit 100")).thenReturn(List.of(Map.of("id",id)));
        service.cleanup();verifyNoInteractions(storage,evidence);verify(jdbc).update("delete from temporary_visual_references where id=?",id);
    }
    @Test void cleanupDeletesOnlyOwnedTemporaryBinary() {
        var service=service();when(jdbc.queryForList("select id,storage_key,storage_object_id from temporary_visual_references where expires_at<=now() limit 100")).thenReturn(List.of(Map.of("id",id,"storage_key","projects/temp/image","storage_object_id",id)));
        service.cleanup();verify(storage).delete("projects/temp/image");verify(jdbc).update("update storage_objects set status='DELETED' where id=?",id);
    }
}
