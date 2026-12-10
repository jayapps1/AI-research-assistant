package com.researchassistant.document.metadata;

import com.researchassistant.document.service.DocumentAuthorizationService;
import com.researchassistant.identity.entity.User;
import com.researchassistant.reference.entity.ReferenceImportFormat;
import com.researchassistant.reference.service.ProjectReferenceRegistryService;
import com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.util.UUID;

/** Upload-time metadata follows exactly the same identity/provenance rules as Reference Review. */
@Service
public class SourceCitationMetadataService {
    private final DocumentAuthorizationService authorization;
    private final ProjectReferenceRegistryService registry;
    private final ReferenceMetadataEnrichmentService enrichment;
    public SourceCitationMetadataService(DocumentAuthorizationService authorization,ProjectReferenceRegistryService registry,ReferenceMetadataEnrichmentService enrichment){
        this.authorization=authorization;this.registry=registry;this.enrichment=enrichment;
    }
    public record ImportMetadataRequest(ReferenceImportFormat format,String content,String doi){}
    @Transactional public void apply(UUID documentId,User user,ImportMetadataRequest request){
        var document=authorization.requireDocumentEditor(documentId,user).document();
        var link=registry.ensureForDocument(document,document.getCurrentVersion(),user);
        String source=request.doi()!=null&&!request.doi().isBlank()?"DOI":request.format()==null?null:request.format().name();
        if(source==null)throw new IllegalArgumentException("Provide a DOI or citation metadata format.");
        var preview=enrichment.preview(link.getId(),user,new ReferenceMetadataEnrichmentService.PreviewRequest(source,request.doi(),request.content(),null));
        if(preview.identifierConflict()||preview.changes().stream().anyMatch(ReferenceMetadataEnrichmentService.Change::protectedValue))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Metadata is protected and requires confirmation. Use Reference Review to compare the candidate and explicitly choose replacements.");
        enrichment.apply(link.getId(),user,new ReferenceMetadataEnrichmentService.ApplyRequest(preview.proposalId(),preview.changes().stream().map(ReferenceMetadataEnrichmentService.Change::field).toList(),false,false));
    }
}
