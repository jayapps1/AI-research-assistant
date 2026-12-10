package com.researchassistant.reference.service;

import com.researchassistant.reference.dto.ReferenceDtos.*;
import com.researchassistant.reference.entity.ReferenceEntry;
import com.researchassistant.reference.repository.ReferenceEntryRepository;
import com.researchassistant.reference.repository.ReferenceAuthorRepository;
import org.springframework.stereotype.Service;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

@Service
public class ReferenceDuplicateDetectionService {
    private final ReferenceEntryRepository referenceRepository;
    private final ReferenceNormalizationService normalizationService;
    private ReferenceAuthorRepository authors;

    @org.springframework.beans.factory.annotation.Autowired
    public ReferenceDuplicateDetectionService(ReferenceEntryRepository references,ReferenceNormalizationService normalization,ReferenceAuthorRepository authors) {
        this(references,normalization); this.authors=authors;
    }

    public ReferenceDuplicateDetectionService(ReferenceEntryRepository referenceRepository, ReferenceNormalizationService normalizationService) {
        this.referenceRepository = referenceRepository;
        this.normalizationService = normalizationService;
    }

    public DuplicateCheckResponse check(DuplicateCheckRequest request) {
        return check(referenceRepository.findAll(), request);
    }

    public DuplicateCheckResponse check(Collection<ReferenceEntry> candidates, DuplicateCheckRequest request) {
        List<DuplicateCandidate> exact = new ArrayList<>();
        List<DuplicateCandidate> possible = new ArrayList<>();
        String doi = normalizationService.normalizeDoi(request.doi());
        if (doi != null) {
            candidates.stream()
                    .filter(reference -> doi.equals(normalizationService.normalizeDoi(reference.getDoi()==null?reference.getNormalizedDoi():reference.getDoi())))
                    .forEach(r -> exact.add(candidate(r, "EXACT_DOI")));
        }
        String title = normalizationService.normalizeTitle(request.title());
        if (title != null) {
            for (ReferenceEntry entry : candidates) {
                String existingDoi=normalizationService.normalizeDoi(entry.getDoi()==null?entry.getNormalizedDoi():entry.getDoi());
                if(doi!=null&&existingDoi!=null)continue; // exact matches already reported; different DOIs are distinct identities
                var names=authorSet(entry);
                String first=normalizationService.normalizeAuthorName(request.firstAuthor());
                if(first!=null&&!names.isEmpty()&&!first.equals(names.getFirst())&&!first.endsWith(" "+names.getFirst()))continue;
                if (entry.getPublicationYear() != null && entry.getPublicationYear().equals(request.publicationYear())
                        && title.equals(normalizationService.normalizeTitle(entry.getTitle()))) {
                    possible.add(candidate(entry, "NORMALIZED_TITLE_YEAR"));
                }
            }
        }
        return new DuplicateCheckResponse(exact, possible);
    }

    public DuplicateConfidence match(ReferenceEntry a,ReferenceEntry b) {
        String ad=normalizationService.normalizeDoi(a.getDoi()==null?a.getNormalizedDoi():a.getDoi());
        String bd=normalizationService.normalizeDoi(b.getDoi()==null?b.getNormalizedDoi():b.getDoi());
        if(ad!=null&&bd!=null)return ad.equals(bd)?DuplicateConfidence.EXACT:null;
        String title=normalizationService.normalizeTitle(a.getTitle());
        if(title==null||title.length()<12||!title.equals(normalizationService.normalizeTitle(b.getTitle())))return null;
        if(a.getPublicationYear()!=null&&b.getPublicationYear()!=null&&!a.getPublicationYear().equals(b.getPublicationYear()))return null;
        boolean year=a.getPublicationYear()!=null&&a.getPublicationYear().equals(b.getPublicationYear());
        var aa=authorSet(a); var ba=authorSet(b);
        boolean author=!aa.isEmpty()&&!ba.isEmpty()&&aa.getFirst().equals(ba.getFirst());
        if(!aa.isEmpty()&&!ba.isEmpty()&&!author)return null;
        String container=normalizationService.normalizeTitle(a.getContainerTitle());
        boolean sameContainer=container!=null&&container.equals(normalizationService.normalizeTitle(b.getContainerTitle()));
        if(year&&author&&(aa.equals(ba)||sameContainer))return DuplicateConfidence.HIGH_CONFIDENCE;
        return year||author||sameContainer?DuplicateConfidence.POSSIBLE:null;
    }

    private List<String> authorSet(ReferenceEntry entry) {
        if(authors==null)return List.of();
        return authors.findAllByReferenceIdOrderByDisplayOrderAsc(entry.getId()).stream().map(a ->
                normalizationService.normalizeAuthorName(a.getLiteralName()!=null&&!a.getLiteralName().isBlank()?a.getLiteralName():a.getFamilyName()))
                .filter(java.util.Objects::nonNull).distinct().toList();
    }

    private DuplicateCandidate candidate(ReferenceEntry entry, String reason) {
        return new DuplicateCandidate(entry.getId(), reason, entry.getTitle(), entry.getPublicationYear());
    }
}
