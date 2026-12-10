package com.researchassistant.evidence.service;

import com.researchassistant.evidence.dto.ProjectEvidenceDtos.ProjectImageAnalysisResult;

public interface ProjectImageAnalysisProvider {

    default ProjectImageAnalysisResult analyzeImage(byte[] bytes,String mime,String filename,String section,com.researchassistant.project.entity.ResearchProject project,com.researchassistant.identity.entity.User user) {
        return analyzeImage(bytes,mime,filename,section,project.getTitle(),project.getDescription());
    }
    boolean isAvailable();

    String providerName();

    ProjectImageAnalysisResult analyzeImage(
            byte[] imageBytes,
            String mimeType,
            String filename,
            String sectionTitle,
            String projectTitle,
            String projectDescription
    );
}
