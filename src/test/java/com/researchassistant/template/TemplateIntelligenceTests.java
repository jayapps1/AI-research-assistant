package com.researchassistant.template;

import com.researchassistant.template.dto.TemplateIntelligence.*;
import com.researchassistant.template.service.*;
import com.researchassistant.analysis.entity.*;
import com.researchassistant.analysis.repository.*;
import com.researchassistant.project.entity.*;
import com.researchassistant.project.service.*;
import com.researchassistant.project.repository.*;
import com.researchassistant.methodology.repository.*;
import com.researchassistant.identity.entity.User;
import com.researchassistant.cache.CacheInvalidationService;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class TemplateIntelligenceTests {
    Profile profile(AcademicWorkspaceType ws, AcademicProjectType pt) {
        return new Profile(1,List.of(ws),pt==null?List.of():List.of(pt),List.of(),List.of(),List.of(),List.of(),List.of(),
            (ws==AcademicWorkspaceType.COURSEWORK?ResearchReportType.COURSEWORK_REPORT:ws==AcademicWorkspaceType.ACADEMIC_RESEARCH?ResearchReportType.RESEARCH_REPORT:ResearchReportType.ACADEMIC_PROJECT_REPORT),List.of(),List.of(),List.of(new Section("testing","System Development","Testing",
                SectionSemanticPurpose.TESTING,true,1,List.of("TEST_RESULTS"),List.of(),SectionGenerationPolicy.PROJECT_EVIDENCE_REQUIRED,List.of())),List.of(),List.of());
    }
    ResearchReportTemplate template(AcademicWorkspaceType ws,AcademicProjectType pt) {
        var t=new ResearchReportTemplate(); t.setId(UUID.randomUUID()); t.setName("Template");t.setSystemTemplate(true);
        t.setIntelligenceProfile(profile(ws,pt)); return t;
    }
    @Test void workspaceProjectMatchingAndRankingWithoutNameHeuristics() {
        var p=new ResearchProject();p.setWorkspaceType(AcademicWorkspaceType.ACADEMIC_PROJECT);p.setAcademicProjectType(AcademicProjectType.SOFTWARE_SYSTEM_DEVELOPMENT);
        var good=template(AcademicWorkspaceType.ACADEMIC_PROJECT,AcademicProjectType.SOFTWARE_SYSTEM_DEVELOPMENT);
        var wrong=template(AcademicWorkspaceType.ACADEMIC_RESEARCH,AcademicProjectType.RESEARCH_BASED_PROJECT);
        wrong.setName("Software System Best Match");
        var match=TemplateIntelligenceService.score(good,p,null);var mismatch=TemplateIntelligenceService.score(wrong,p,null);
        assertThat(match.compatibilityScore()).isGreaterThan(mismatch.compatibilityScore());
        assertThat(match.matchingReasons()).hasSize(3);assertThat(mismatch.warnings()).hasSize(3);
        assertThat(mismatch.recommended()).isFalse();
        assertThat(match.missingCompatibilityInformation()).anyMatch(s -> s.contains("Institution"));
    }
    @Test void unknownMetadataNeverFabricatesCompatibility() {
        var t=new ResearchReportTemplate();t.setName("Software");
        var unknown=new ResearchProject();unknown.setWorkspaceType(null);
        var result=TemplateIntelligenceService.score(t,unknown,null);
        assertThat(result.recommended()).isFalse();assertThat(result.compatibilityScore()).isZero();
        assertThat(result.missingCompatibilityInformation()).hasSize(9);
    }
    @Test void courseworkAndResearchHaveDifferentMatches() {
        var p=new ResearchProject();p.setWorkspaceType(AcademicWorkspaceType.COURSEWORK);
        assertThat(TemplateIntelligenceService.score(template(AcademicWorkspaceType.COURSEWORK,null),p,null).recommended()).isTrue();
        assertThat(TemplateIntelligenceService.score(template(AcademicWorkspaceType.ACADEMIC_RESEARCH,null),p,null).recommended()).isFalse();
    }
    @Test void profileRoundTrip() {
        var converter=new TemplateProfileConverter();var p=profile(AcademicWorkspaceType.COURSEWORK,null);
        assertThat(converter.convertToEntityAttribute(converter.convertToDatabaseColumn(p))).isEqualTo(p);
    }
    @Test void crossProjectAccessRejectedBeforeTemplateLookup() {
        var auth=mock(ProjectAuthorizationService.class);var templates=mock(ResearchReportTemplateRepository.class);
        var service=new TemplateIntelligenceService(auth,templates,null,null,null,null,null,null);
        var id=UUID.randomUUID(); var user=new User();
        when(auth.requireProjectViewer(id,user)).thenThrow(new IllegalStateException("denied"));
        assertThatThrownBy(() -> service.compatibility(id,UUID.randomUUID(),user)).hasMessage("denied");
        verifyNoInteractions(templates);
    }
    @Test void generationContextDeclaresExpectationsWithoutInventingEvidence() {
        var t=template(AcademicWorkspaceType.ACADEMIC_PROJECT,AcademicProjectType.SOFTWARE_SYSTEM_DEVELOPMENT);
        var r=new ResearchReport();r.setTemplate(t);
        var s=new ResearchReportSection();s.setHeading("Testing");s.setSemanticPurpose(SectionSemanticPurpose.TESTING);
        String context=com.researchassistant.analysis.service.ReportSectionPromptBuilder.templateContext(r,s);
        assertThat(context).contains("Template", "TEST_RESULTS", "requirements, not proof", "Never invent evidence");
    }
    @Test void crossProjectApplyRequiresEditorBeforeAnyLookup() {
        var auth=mock(ProjectAuthorizationService.class);var templates=mock(ResearchReportTemplateRepository.class);
        var service=new TemplateIntelligenceService(auth,templates,null,null,null,null,null,null);
        var id=UUID.randomUUID();var user=new User();
        when(auth.requireProjectEditor(id,user)).thenThrow(new IllegalStateException("denied"));
        assertThatThrownBy(() -> service.apply(id,UUID.randomUUID(),user)).hasMessage("denied");verifyNoInteractions(templates);
    }
    @Test void previewAndApplyKeepExistingSectionIdentityContentAndHistory() {
        var auth=mock(ProjectAuthorizationService.class);var templates=mock(ResearchReportTemplateRepository.class);
        var reports=mock(ResearchReportRepository.class);var sections=mock(ResearchReportSectionRepository.class);
        var chapters=mock(ResearchReportChapterRepository.class);var projects=mock(ResearchProjectRepository.class);
        var methods=mock(MethodologyRepository.class);var cache=mock(CacheInvalidationService.class);
        var p=new ResearchProject();p.setId(UUID.randomUUID());var user=new User();
        var context=mock(ProjectAuthorizationContext.class);when(context.project()).thenReturn(p);
        when(auth.requireProjectViewer(p.getId(),user)).thenReturn(context);when(auth.requireProjectEditor(p.getId(),user)).thenReturn(context);
        var t=template(AcademicWorkspaceType.ACADEMIC_PROJECT,AcademicProjectType.SOFTWARE_SYSTEM_DEVELOPMENT);
        when(templates.findById(t.getId())).thenReturn(Optional.of(t));when(methods.findAllByProjectIdOrderByRevisionNumberDesc(p.getId())).thenReturn(List.of());
        var r=new ResearchReport();r.setId(UUID.randomUUID());r.setProject(p);
        var ch=new ResearchReportChapter();ch.setId(UUID.randomUUID());ch.setReport(r);ch.setTitle("System Development");
        var s=new ResearchReportSection();s.setId(UUID.randomUUID());s.setHeading("Background");s.setContent("Accepted content");s.setChapter(ch);s.setRevisionNumber(8);
        when(reports.findFirstByProjectIdOrderByUpdatedAtDesc(p.getId())).thenReturn(Optional.of(r));when(reports.findByIdForUpdate(r.getId())).thenReturn(Optional.of(r));
        when(sections.findAllByChapterReportId(r.getId())).thenReturn(List.of(s));when(chapters.findAllByReportIdOrderByDisplayOrderAsc(r.getId())).thenReturn(List.of(ch));
        when(sections.save(any())).thenAnswer(inv -> inv.getArgument(0));
        var service=new TemplateIntelligenceService(auth,templates,reports,sections,chapters,projects,methods,cache);
        var preview=service.preview(p.getId(),t.getId(),user);assertThat(preview.newRequiredAreas()).containsExactly("Testing");assertThat(preview.existingContentPreserved()).contains("Background");
        service.apply(p.getId(),t.getId(),user);
        assertThat(s.getContent()).isEqualTo("Accepted content");assertThat(s.getRevisionNumber()).isEqualTo(8);
        verify(sections).save(argThat(v -> v.getHeading().equals("Testing") && v.isRequired()));
        verify(sections,never()).delete(any());verify(chapters,never()).delete(any());
        assertThat(p.getReportTemplate()).isSameAs(t);
    }
}
