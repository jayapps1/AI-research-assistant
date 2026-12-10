package com.researchassistant.academic.artifact;

import java.util.List;
import java.util.UUID;

/** Illustration providers must include established usage/credit accounting before being enabled. */
public interface AcademicVisualGenerationProvider {
    record Request(UUID projectId,UUID sectionId,UUID userId,String instruction,List<String> groundedConcepts) {}
    record Result(byte[] png,String provider,String model) {}
    boolean available();
    Result generate(Request request);
}
