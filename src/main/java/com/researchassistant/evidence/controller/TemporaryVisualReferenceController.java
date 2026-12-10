package com.researchassistant.evidence.controller;

import com.researchassistant.evidence.service.*;
import com.researchassistant.identity.service.AuthenticatedUserResolver;
import org.springframework.security.core.Authentication;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.*;
import java.io.IOException;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/visual-references")
public class TemporaryVisualReferenceController {
    private final TemporaryVisualReferenceService references;
    private final SafeRemoteImageImporter remote;
    private final AuthenticatedUserResolver users;
    public TemporaryVisualReferenceController(TemporaryVisualReferenceService references,SafeRemoteImageImporter remote,AuthenticatedUserResolver users){this.references=references;this.remote=remote;this.users=users;}
    public record Selection(UUID sectionId,UUID evidenceId,String url) {}
    @PostMapping("/upload")
    public TemporaryVisualReferenceService.Reference upload(@PathVariable UUID projectId,@RequestParam UUID sectionId,@RequestParam MultipartFile file,Authentication auth)throws IOException {
        return references.upload(projectId,sectionId,file,users.requireActiveUser(auth));
    }
    @PostMapping("/evidence")
    public TemporaryVisualReferenceService.Reference evidence(@PathVariable UUID projectId,@RequestBody Selection request,Authentication auth){return references.selectEvidence(projectId,request.sectionId(),request.evidenceId(),users.requireActiveUser(auth));}
    @PostMapping("/url")
    public TemporaryVisualReferenceService.Reference url(@PathVariable UUID projectId,@RequestBody Selection request,Authentication auth){
        var user=users.requireActiveUser(auth);references.validateSelection(projectId,request.sectionId(),List.of(),user);
        var downloaded=remote.download(request.url());return references.create(projectId,request.sectionId(),downloaded.bytes(),downloaded.mime(),downloaded.filename(),request.url(),user);
    }
    @PostMapping("/{id}/analyze")
    public TemporaryVisualReferenceService.Reference analyze(@PathVariable UUID projectId,@PathVariable UUID id,Authentication auth)throws IOException{
        var result=references.analyze(projectId,id,users.requireActiveUser(auth));
        if(!"COMPLETED".equals(result.analysisStatus()))throw new VisualReferenceException("IMAGE_ANALYSIS_UNAVAILABLE","Image understanding is not currently available. Your image is retained; retry analysis or deselect it.");
        return result;
    }
    @DeleteMapping("/{id}")
    public void remove(@PathVariable UUID projectId,@PathVariable UUID id,Authentication auth){references.remove(projectId,id,users.requireActiveUser(auth));}
    @GetMapping("/{id}/content")
    public ResponseEntity<byte[]> content(@PathVariable UUID projectId,@PathVariable UUID id,Authentication auth)throws IOException {
        var user=users.requireActiveUser(auth);var reference=references.get(projectId,id,user);
        try(var input=references.content(projectId,id,user).contentStream()) {
            byte[] bytes=input.readNBytes(ReferenceImagePolicy.MAX_BYTES+1);
            ReferenceImagePolicy.validate(bytes,reference.mimeType());
            return ResponseEntity.ok().contentType(MediaType.parseMediaType(reference.mimeType())).cacheControl(CacheControl.noStore()).header("X-Content-Type-Options","nosniff").header("Content-Security-Policy","default-src 'none'; sandbox").body(bytes);
        }
    }
    @ExceptionHandler(VisualReferenceException.class)
    public ResponseEntity<Map<String,String>> failure(VisualReferenceException ex){return ResponseEntity.badRequest().body(Map.of("code",ex.getCode(),"message",ex.getMessage()));}
}
