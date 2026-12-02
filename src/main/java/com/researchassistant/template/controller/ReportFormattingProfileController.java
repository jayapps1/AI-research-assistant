package com.researchassistant.template.controller;

import com.researchassistant.identity.service.AuthenticatedUserResolver;
import com.researchassistant.template.formatting.ReportFormattingProfile;
import com.researchassistant.template.service.ReportFormattingProfileService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class ReportFormattingProfileController {

    private final ReportFormattingProfileService profileService;
    private final AuthenticatedUserResolver authenticatedUserResolver;

    public ReportFormattingProfileController(
            ReportFormattingProfileService profileService,
            AuthenticatedUserResolver authenticatedUserResolver
    ) {
        this.profileService = profileService;
        this.authenticatedUserResolver = authenticatedUserResolver;
    }

    /** The canonical, resolved formatting profile used by editor, A4 preview, DOCX and PDF. */
    @GetMapping("/reports/{reportId}/formatting-profile")
    public ReportFormattingProfile.View getFormattingProfile(
            Authentication authentication,
            @PathVariable UUID reportId
    ) {
        return profileService.getProfile(reportId, authenticatedUserResolver.requireActiveUser(authentication));
    }
}
