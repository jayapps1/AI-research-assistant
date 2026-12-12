package com.researchassistant.template.service;

import com.researchassistant.analysis.entity.ResearchReportTemplate;
import com.researchassistant.analysis.repository.ResearchReportTemplateRepository;
import com.researchassistant.project.entity.AcademicProjectType;
import com.researchassistant.project.entity.AcademicWorkspaceType;
import com.researchassistant.template.dto.AcademicTemplateDtos.RecommendedTemplateResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class TemplateRelevanceService {

    private final ResearchReportTemplateRepository templateRepository;

    public TemplateRelevanceService(ResearchReportTemplateRepository templateRepository) {
        this.templateRepository = templateRepository;
    }

    /**
     * Ranks system and custom templates based on contextual relevance:
     * - workspaceType match
     * - projectType match (e.g. software/system development vs general empirical research)
     * - department & institution alignment
     * Irrelevant templates (e.g. nursing, business, lab) are pushed to the bottom.
     */
    @Transactional(readOnly = true)
    public List<RecommendedTemplateResponse> getRecommendedTemplates(
            AcademicWorkspaceType workspaceType,
            AcademicProjectType projectType,
            String institution,
            String department,
            String documentType
    ) {
        var project = new com.researchassistant.project.entity.ResearchProject();
        project.setWorkspaceType(workspaceType); project.setAcademicProjectType(projectType);
        project.setInstitution(institution); project.setDepartment(department);
        return templateRepository.findAll().stream().filter(ResearchReportTemplate::isSystemTemplate)
            .map(t -> { var result=TemplateIntelligenceService.score(t,project,null);
                return new RecommendedTemplateResponse(t.getId(),t.getName(),t.getType().name(),t.getInstitution(),
                    t.getDepartment(),t.getSupportedWorkspaceTypes(),t.getDescription(),t.isSystemTemplate(),
                    result.compatibilityScore(),String.join("; ",result.matchingReasons())+"; "+String.join("; ",result.warnings())+"; "+String.join("; ",result.missingCompatibilityInformation())); })
            .sorted(Comparator.comparingInt(RecommendedTemplateResponse::relevanceScore).reversed().thenComparing(RecommendedTemplateResponse::name)).toList();
    }
}
