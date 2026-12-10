package com.researchassistant.academic.artifact;

@org.springframework.stereotype.Component
public class DisabledAcademicVisualGenerationProvider implements AcademicVisualGenerationProvider {
    public boolean available(){return false;}
    public Result generate(Request request){throw new com.researchassistant.evidence.service.VisualReferenceException("IMAGE_GENERATION_UNAVAILABLE","AI image generation is not currently available. Use /diagram for a technical figure.");}
}
