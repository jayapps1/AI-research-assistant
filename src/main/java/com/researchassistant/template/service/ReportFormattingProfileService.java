package com.researchassistant.template.service;

import com.researchassistant.analysis.entity.ResearchReport;
import com.researchassistant.analysis.repository.ResearchReportRepository;
import com.researchassistant.common.exception.ResourceNotFoundException;
import com.researchassistant.identity.entity.User;
import com.researchassistant.project.service.ProjectAuthorizationService;
import com.researchassistant.template.formatting.ReportFormattingProfile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Serves the single canonical formatting profile of a report to every frontend consumer
 * (section editor, final document editor, A4 preview). Pure data lookup: never invokes AI.
 */
@Service
public class ReportFormattingProfileService {

    private final ResearchReportRepository reportRepository;
    private final ProjectAuthorizationService projectAuthorizationService;

    public ReportFormattingProfileService(
            ResearchReportRepository reportRepository,
            ProjectAuthorizationService projectAuthorizationService
    ) {
        this.reportRepository = reportRepository;
        this.projectAuthorizationService = projectAuthorizationService;
    }

    @Transactional(readOnly = true)
    public ReportFormattingProfile.View getProfile(UUID reportId, User user) {
        ResearchReport report = reportRepository.findById(reportId)
                .orElseThrow(() -> new ResourceNotFoundException("Report not found."));
        projectAuthorizationService.requireProjectViewer(report.getProject().getId(), user);
        return ReportFormattingProfile.forReport(report).toView();
    }
}
