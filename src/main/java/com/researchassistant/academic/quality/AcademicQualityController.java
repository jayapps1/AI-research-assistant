package com.researchassistant.academic.quality;

import com.researchassistant.identity.service.AuthenticatedUserResolver;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/reports/{reportId}/quality")
public class AcademicQualityController {
    private final AcademicQualityService quality;
    private final AuthenticatedUserResolver users;
    public AcademicQualityController(AcademicQualityService quality,AuthenticatedUserResolver users){this.quality=quality;this.users=users;}
    @GetMapping public AcademicQualityService.View get(Authentication auth,@PathVariable UUID reportId){return quality.validate(reportId,users.requireActiveUser(auth));}
    @PostMapping("/check") public AcademicQualityService.View check(Authentication auth,@PathVariable UUID reportId,@Valid @RequestBody AcademicQualityService.CheckRequest request){return quality.preview(reportId,users.requireActiveUser(auth),request);}
    @PostMapping("/check-document") public AcademicQualityService.View checkDocument(Authentication auth,@PathVariable UUID reportId,@Valid @RequestBody AcademicQualityService.DocumentCheckRequest request){return quality.previewDocument(reportId,users.requireActiveUser(auth),request);}
    @PostMapping("/review") public AcademicQualityService.View review(Authentication auth,@PathVariable UUID reportId,@Valid @RequestBody AcademicQualityService.ReviewRequest request){return quality.review(reportId,users.requireActiveUser(auth),request);}
}
