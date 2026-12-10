package com.researchassistant.academic.quality;

import com.researchassistant.analysis.entity.SectionSemanticPurpose;

public final class HumanAcademicWritingPolicy {

    private HumanAcademicWritingPolicy() {}

    public static String citationDensityGuidance(SectionSemanticPurpose purpose) {
        if (purpose == null) return "CONTEXTUAL: Adapt citation density to the specific purpose of the section.";
        return switch (purpose) {
            case BACKGROUND ->
                    "CITATION DENSITY: MODERATE TO HIGH. Support domain background facts, context statistics, and established problem claims with citations. Explain the project's specific positioning in clear researcher voice.";
            case PROBLEM_STATEMENT ->
                    "CITATION DENSITY: LOW TO MODERATE. Support problem existence with 1–2 strong citations. Explain the specific deficiency, affected stakeholders, and proposed response in clear project voice. Do NOT turn this into a literature review.";
            case SIGNIFICANCE ->
                    "CITATION DENSITY: LOW TO MODERATE. Explain practical, technical, and academic significance primarily in project voice. Use literature selectively.";
            case OBJECTIVES ->
                    "CITATION DENSITY: NORMALLY NONE. Objectives are project-derived decisions. Do not attach artificial citations to project objectives.";
            case RESEARCH_QUESTIONS ->
                    "CITATION DENSITY: NORMALLY NONE. Research questions are derived from the problem and objectives. Do not attach citations to research questions.";
            case SCOPE ->
                    "CITATION DENSITY: NORMALLY NONE TO LOW. Project boundaries and scope delimitations are project decisions. Use citations only if referencing external standards or laws.";
            case LITERATURE_REVIEW ->
                    "CITATION DENSITY: HIGH. Synthesize multiple sources thematically into a coherent narrative. Compare methods, findings, agreements, disagreements, and gaps. Do not list sources paper-by-paper.";
            case RELATED_SYSTEMS ->
                    "CITATION DENSITY: HIGH. Require verified citations or authoritative documentation for every named external system.";
            case CONCEPTUAL_FRAMEWORK, THEORETICAL_FRAMEWORK ->
                    "CITATION DENSITY: MODERATE TO HIGH. Cite external theories and models, then explain project-specific application in researcher voice.";
            case METHODOLOGY ->
                    "CITATION DENSITY: SELECTIVE. Cite established research methods, sampling techniques, or validated instruments. Do NOT cite user-approved methods or tools as if literature selected them for the project.";
            case SYSTEM_REQUIREMENTS, SYSTEM_DESIGN ->
                    "CITATION DENSITY: LOW. Requirements and architecture are project design decisions. Do not manufacture citations for standard programming tools or frameworks.";
            case IMPLEMENTATION ->
                    "CITATION DENSITY: NORMALLY NONE. Describe actual project implementation evidence, codebase facts, and screenshots in clear project voice.";
            case FINDINGS ->
                    "CITATION DENSITY: NORMALLY NONE (PROJECT EVIDENCE REQUIRED). Derive findings directly from actual project data and analysis. Do NOT fill results with literature citations.";
            case DISCUSSION ->
                    "CITATION DENSITY: MODERATE TO HIGH. Combine actual project findings with relevant literature to compare results against prior work.";
            case CONCLUSIONS ->
                    "CITATION DENSITY: NORMALLY LOW OR NONE. Synthesize what the project established. Do not introduce new literature unnecessarily.";
            case RESEARCH_GAP ->
                    "CITATION DENSITY: MODERATE TO HIGH. Ground identified gaps in reviewed literature; bound statements to 'within reviewed sources'.";
            default ->
                    "CITATION DENSITY: CONTEXTUAL. Use citations where external factual claims require support; use project voice for authorial choices.";
        };
    }

    public static String writingVoiceInstructions() {
        return """
                HUMAN ACADEMIC WRITING VOICE & RHYTHM INSTRUCTIONS:
                - Write in a natural, authoritative human academic voice appropriate to the discipline.
                - VARY SENTENCE STRUCTURE AND LENGTH: Avoid repetitive paragraph patterns. Mix short, direct statements with compound analytical sentences.
                - AVOID FORMULAIC TRANSITIONS: Do NOT repeatedly begin sentences with 'Furthermore...', 'Moreover...', 'In addition...', 'It is important to note...', 'This underscores...', or 'The reviewed literature suggests...'.
                - RESEARCHER / PROJECT VOICE: State project decisions directly (e.g., 'The proposed system will separate presentation, application and data responsibilities.') rather than passive literature framing ('The evidence provides a basis for considering...').
                - Keep the student's actual project terminology consistent across chapters; explain concrete responsibilities and reasons, not generic benefits.
                - Avoid marketing language and repetitive filler such as 'robust', 'seamless' and 'cutting-edge'. These are not banned words; use them only when a specific supported meaning warrants them.
                - Vary paragraph openings. Do not append a mini-conclusion to every subsection or repeat adjacent sections' arguments.
                - DOCUMENT TYPE: For PROJECT_PROPOSAL use proposed/planned language: 'will use', 'will consist of', 'will employ'. Never claim successful implementation, test success or measured results without verified evidence and an appropriate report context.
                - For implementation and results in a project report, describe actual evidence with bounded claims; do not blindly use proposal tense or convert a design into completed work.
                - EVIDENCE AUTHORITY: Approved decisions govern planned choices; the project brief governs context; verified execution records support implementation/results; scholarly sources support external claims; temporary visual references support interpretation only; AI illustrations explain concepts only.
                - Use selected visual observations faithfully. Visible architecture labels may establish design relationships; screenshots cannot prove hidden backend behaviour, security, API success or performance.
                - Never invent a figure number. Refer through supplied application figure bindings; when no binding exists, refer to 'the supplied architecture reference' or its actual descriptive title.
                - This policy aims at good academic writing, never detector evasion. Do not add errors, anecdotes, slang or fabricated citations.
                - NATURAL CITATION PLACEMENT: Integrate parenthetical citations (e.g., '(Addison et al., 2024)') or narrative citations (e.g., 'Addison et al. (2024) observed...') naturally.
                - CITATION SYNTHESIS: Combine multiple sources supporting one claim into a single parenthetical citation (e.g., '(Addison et al., 2024; Choruma et al., 2024)').
                - NO CITATION SATURATION: When two or three consecutive sentences form one coherent argument supported by one source, do NOT repeat the identical citation marker at the end of every single sentence.
                """;
    }
}
