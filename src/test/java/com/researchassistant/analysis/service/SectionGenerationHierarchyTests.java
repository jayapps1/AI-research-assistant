package com.researchassistant.analysis.service;

import com.researchassistant.analysis.entity.*;
import com.researchassistant.common.enums.ContentOrigin;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

class SectionGenerationHierarchyTests {
    ResearchReportChapter chapter = chapter();
    static ResearchReportChapter chapter() { var c=new ResearchReportChapter();c.setId(UUID.randomUUID());return c; }
    ResearchReportSection section(String title, SectionSemanticPurpose purpose, ResearchReportSection parent) {
        var s=new ResearchReportSection();s.setId(UUID.randomUUID());s.setChapter(chapter);s.setHeading(title);s.setSemanticPurpose(purpose);s.setParentSection(parent);return s;
    }
    @Test void actualChildrenDetermineContainerRegardlessOfNumbering() {
        var parent=section("Main Objectives",SectionSemanticPurpose.OBJECTIVES,null);parent.setSectionNumber("99.100");
        var general=section("General Objective",SectionSemanticPurpose.OBJECTIVES,parent);general.setSectionNumber("2");
        var specific=section("Specific Objectives",SectionSemanticPurpose.OBJECTIVES,parent);
        var view=SectionGenerationHierarchy.inspect(parent,id->id.equals(parent.getId())?List.of(general,specific):List.of());
        assertThat(view.container()).isTrue();assertThat(view.introductionAllowed()).isFalse();
        assertThatThrownBy(view::requireGenerationAllowed).hasMessageContaining("structural container");
        assertThat(SectionGenerationHierarchy.objectiveRole(general)).isEqualTo("GENERAL");
        assertThat(SectionGenerationHierarchy.objectiveRole(specific)).isEqualTo("SPECIFIC");
    }
    @Test void objectivesWithoutChildrenCanContainCombinedObjectiveContent() {
        var leaf=section("Objectives",SectionSemanticPurpose.OBJECTIVES,null);
        var view=SectionGenerationHierarchy.inspect(leaf,id->List.of());
        assertThat(view.container()).isFalse();assertThat(SectionGenerationHierarchy.objectiveRole(leaf)).isEqualTo("COMBINED");
        assertThatCode(()->SectionGenerationHierarchy.validateBody(leaf,view,"### General Objective\nTo develop the project.\n\n### Specific Objectives\n1. Analyse requirements.")).doesNotThrowAnyException();
    }
    @Test void literatureAndDesignParentsAllowOnlyIntroductionsWithoutDescendantHeadings() {
        for(var purpose:List.of(SectionSemanticPurpose.LITERATURE_REVIEW,SectionSemanticPurpose.SYSTEM_DESIGN)) {
            var parent=section(purpose.name(),purpose,null);var child=section("Database Design",SectionSemanticPurpose.SYSTEM_DESIGN,parent);
            var view=SectionGenerationHierarchy.inspect(parent,id->id.equals(parent.getId())?List.of(child):List.of());
            assertThat(view.introductionAllowed()).isTrue();assertThat(view.contract()).contains("STRUCTURAL_CONTAINER","Database Design","ONLY one short");
            assertThatCode(()->SectionGenerationHierarchy.validateBody(parent,view,"This section introduces the concepts developed in its subsections.")).doesNotThrowAnyException();
            for(String body:List.of("### Database Design\nInvented schema", "**Database Design:** Details", "Introduction.\n\n1. A design specification"))
                assertThatThrownBy(()->SectionGenerationHierarchy.validateBody(parent,view,body)).isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        }
    }
    @Test void templateCanForbidParentIntroductionOrExplicitlyAllowOne() {
        var parent=section("Literature Review",SectionSemanticPurpose.LITERATURE_REVIEW,null);var child=section("Concept A",SectionSemanticPurpose.CUSTOM,parent);
        parent.setTemplateGuidance("Heading only; no introduction");
        assertThat(SectionGenerationHierarchy.inspect(parent,id->id.equals(parent.getId())?List.of(child):List.of()).introductionAllowed()).isFalse();
        parent.setSemanticPurpose(SectionSemanticPurpose.CUSTOM);parent.setTemplateGuidance("Write an introductory paragraph before the subsections");
        assertThat(SectionGenerationHierarchy.inspect(parent,id->id.equals(parent.getId())?List.of(child):List.of()).introductionAllowed()).isTrue();
    }
    @Test void generalAndSpecificLeafBoundariesDoNotIncludeParentOrSiblingContent() {
        var parent=section("Main Objectives",SectionSemanticPurpose.OBJECTIVES,null);
        var general=section("General Objective",SectionSemanticPurpose.OBJECTIVES,parent);
        var view=SectionGenerationHierarchy.inspect(general,id->List.of());
        assertThatCode(()->SectionGenerationHierarchy.validateBody(general,view,"To design and develop a marketplace addressing the approved coordination problem.")).doesNotThrowAnyException();
        for(String body:List.of("### Specific Objectives\n1. Analyse requirements", "Main Objectives\nTo develop a platform", "1. Develop a platform\n2. Test it"))
            assertThatThrownBy(()->SectionGenerationHierarchy.validateBody(general,view,body)).isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
    }
    @Test void deterministicRepairRequiresUneditedAiContentAndEmptyMatchingChildren() {
        var parent=section("Main Objectives",SectionSemanticPurpose.OBJECTIVES,null);parent.setOrigin(ContentOrigin.AI_GENERATED);
        parent.setContent("### General Objective\n\nTo develop a marketplace.\n\n### Specific Objectives\n\n1. Analyse requirements.\n2. Design the marketplace.\n3. Test the implementation.");
        var general=section("General Objective",SectionSemanticPurpose.OBJECTIVES,parent);var specific=section("Specific Objectives",SectionSemanticPurpose.OBJECTIVES,parent);
        var view=SectionGenerationHierarchy.inspect(parent,id->id.equals(parent.getId())?List.of(general,specific):List.of());var rich=new ReportRichTextService();
        var plan=SectionGenerationHierarchy.objectiveRepairPlan(parent,view,rich);
        assertThat(plan.get(general.getId())).isEqualTo("To develop a marketplace.");assertThat(plan.get(specific.getId())).startsWith("1. Analyse").doesNotContain("General Objective","Specific Objectives");
        parent.setManuallyEdited(true);assertThat(SectionGenerationHierarchy.objectiveRepairPlan(parent,view,rich)).isEmpty();
        parent.setManuallyEdited(false);specific.setContent("User content");assertThat(SectionGenerationHierarchy.objectiveRepairPlan(parent,view,rich)).isEmpty();
        specific.setContent(null);parent.setContent("User introduction\n"+parent.getContent());assertThat(SectionGenerationHierarchy.objectiveRepairPlan(parent,view,rich)).isEmpty();
    }
    @Test void inconsistentRelationshipsAreAConflictInsteadOfAnInternalServerError() {
        var parent=section("Main Objectives",SectionSemanticPurpose.OBJECTIVES,null);var child=section("General Objective",SectionSemanticPurpose.OBJECTIVES,parent);
        child.setChapter(chapter());
        assertThatThrownBy(()->SectionGenerationHierarchy.inspect(parent,id->List.of(child))).isInstanceOf(org.springframework.web.server.ResponseStatusException.class).hasMessageContaining("hierarchy is inconsistent");
    }
}
