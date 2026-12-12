package com.researchassistant.intelligence;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import com.researchassistant.project.entity.ResearchProject;
import com.researchassistant.analysis.entity.*;
import com.researchassistant.evidence.service.ProjectEvidenceService;
import static org.assertj.core.api.Assertions.*;
class EvidenceSectionOwnershipTests {
 @Test void acceptsOwnedSectionAndRejectsForeignSection() {
  UUID projectId=UUID.randomUUID();var project=new ResearchProject();project.setId(projectId);
  var report=new ResearchReport();report.setProject(project);var chapter=new ResearchReportChapter();chapter.setReport(report);
  var section=new ResearchReportSection();section.setChapter(chapter);
  assertThatCode(()->ProjectEvidenceService.requireSectionOwnership(section,projectId)).doesNotThrowAnyException();
  assertThatThrownBy(()->ProjectEvidenceService.requireSectionOwnership(section,UUID.randomUUID())).isInstanceOf(com.researchassistant.common.error.CodedApiException.class).hasMessageContaining("same project");
 }
}
