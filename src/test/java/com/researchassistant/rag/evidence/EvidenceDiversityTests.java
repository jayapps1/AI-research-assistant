package com.researchassistant.rag.evidence;

import com.researchassistant.retrieval.dto.EvidenceCandidate;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

class EvidenceDiversityTests {
    EvidenceCandidate candidate(UUID document, double score) {
        return new EvidenceCandidate(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), document,
                "DOC", UUID.randomUUID(), 1, 1, 1, "Relevant source evidence", null, null, score, "Source");
    }

    @Test void strongSinglePaperCannotDisplaceOtherAuthorizedSources() {
        UUID a=UUID.randomUUID(), b=UUID.randomUUID(), c=UUID.randomUUID();
        var candidates=new ArrayList<EvidenceCandidate>();
        for(int i=0;i<10;i++) candidates.add(candidate(a, 1.0-i*0.01));
        candidates.add(candidate(b, 0.8)); candidates.add(candidate(c, 0.7));
        var selected=EvidenceBundleService.diversifiedCandidates(candidates, 4).subList(0,4);
        assertThat(selected.stream().map(EvidenceCandidate::documentId)).contains(a,b,c);
        assertThat(selected.stream().filter(x->x.documentId().equals(a)).count()).isEqualTo(2);
    }

    @Test void selectedSingleSourceNeverExpandsToOtherDocumentsAndDuplicatesAreRemoved() {
        UUID a=UUID.randomUUID(), b=UUID.randomUUID();
        var one=candidate(a,1.0); var two=candidate(b,0.8);
        assertThat(EvidenceBundleService.diversifiedCandidates(List.of(one),10)).containsExactly(one);
        assertThat(EvidenceBundleService.diversifiedCandidates(List.of(one,one,two),10)).containsExactly(one,two);
    }
}
