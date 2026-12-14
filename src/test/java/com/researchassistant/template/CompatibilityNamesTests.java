package com.researchassistant.template;
import com.researchassistant.template.service.*;
import com.researchassistant.project.entity.*;
import com.researchassistant.analysis.entity.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class CompatibilityNamesTests {
    @Test void explicitInstitutionAliasesResolveWithoutFuzzyAuthority() {
        assertThat(CompatibilityNames.canonical("Institution","TTU")).isEqualTo(CompatibilityNames.canonical("Institution","Takoradi Technical Univ."));
        assertThat(CompatibilityNames.canonical("Institution","TTU")).isEqualTo(CompatibilityNames.canonical("Institution","Takoradi Technical University"));
        assertThat(CompatibilityNames.canonical("Institution","Takoradi University")).isNotEqualTo(CompatibilityNames.canonical("Institution","TTU"));
    }
    @Test void desiredDocumentDoesNotDependOnSelectedTemplate() {
        var project=new ResearchProject();project.setWorkspaceType(AcademicWorkspaceType.COURSEWORK);
        var template=new ResearchReportTemplate();template.setType(ResearchReportType.THESIS);project.setReportTemplate(template);
        assertThat(TemplateIntelligenceService.desiredDocument(project)).isEqualTo(ResearchReportType.COURSEWORK_REPORT);
    }
}
