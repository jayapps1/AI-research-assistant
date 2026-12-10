package com.researchassistant.document.metadata;

import java.util.Optional;

public interface BibliographicMetadataProvider {
    String name();
    boolean available();
    Optional<BibliographicMetadata> resolve(BibliographicMetadata seed);
    default java.util.List<BibliographicMetadata> candidates(BibliographicMetadata seed){return resolve(seed).map(java.util.List::of).orElse(java.util.List.of());}
}
