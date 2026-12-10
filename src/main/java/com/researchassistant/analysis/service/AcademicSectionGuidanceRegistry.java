package com.researchassistant.analysis.service;

import com.researchassistant.analysis.entity.SectionSemanticPurpose;
import com.researchassistant.project.entity.AcademicProjectType;
import com.researchassistant.project.entity.AcademicWorkspaceType;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class AcademicSectionGuidanceRegistry {

    public record AcademicSectionGuidanceDto(
            String purpose,
            String title,
            String purposeSummary,
            List<String> usuallyInclude,
            List<String> avoid,
            String citationGuidance,
            String proposalGuidance,
            List<String> whatAiUses,
            List<String> temporarySuggestions,
            String helperText
    ) {}

    public AcademicSectionGuidanceDto resolve(
            SectionSemanticPurpose semanticPurpose,
            AcademicWorkspaceType workspaceType,
            AcademicProjectType projectType,
            String documentType,
            String sectionTitle
    ) {
        SectionSemanticPurpose purpose = semanticPurpose != null ? semanticPurpose : SectionSemanticPurpose.CUSTOM;
        boolean isProposal = documentType != null && documentType.toUpperCase().contains("PROPOSAL");
        String title = (sectionTitle != null && !sectionTitle.isBlank()) ? sectionTitle : formatName(purpose.name());

        List<String> defaultWhatAiUses = List.of(
                "Project Brief (title, aim, objectives, scope)",
                "Approved project decisions and custom fields",
                "Current document type (" + (documentType != null ? documentType : "REPORT") + ")",
                "Institutional guideline / template context (if uploaded)",
                "Indexed project scholarly references (when evidence is required)",
                "Source retrieval scope and temporary instructions",
                "Selected slash commands (/table, /diagram, /chart, etc.)"
        );

        String proposalGuidanceText = isProposal
                ? "Use proposed/planned language (e.g., 'will develop', 'is expected to'). Completed work claims require preliminary evidence."
                : "Report completed work in appropriate tense. Claims of completion require actual project execution or test evidence.";

        String heading=title.toLowerCase(java.util.Locale.ROOT).replace('-', ' ');
        String refined=null, helper=null;
        List<String> suggestions=List.of();
        if(purpose==SectionSemanticPurpose.SYSTEM_REQUIREMENTS && heading.contains("non functional")) {
            refined="NON_FUNCTIONAL_REQUIREMENTS"; helper="Describe measurable or assessable quality attributes and operational constraints such as usability, security, reliability, performance, maintainability, accessibility and interoperability.";
            suggestions=List.of("Use measurable quality criteria.","Explain operational constraints.","Address accessibility and security.");
        } else if(purpose==SectionSemanticPurpose.SYSTEM_REQUIREMENTS && heading.contains("functional")) {
            refined="FUNCTIONAL_REQUIREMENTS"; helper="Describe the behaviours and services the proposed system must provide, organised around users, workflows and system functions.";
            suggestions=List.of("Organise requirements by actor and workflow.","Specify system inputs and outputs.","Use assessable acceptance criteria.");
        } else if(purpose==SectionSemanticPurpose.SIGNIFICANCE || purpose==SectionSemanticPurpose.CUSTOM && heading.contains("justification")) {
            refined="JUSTIFICATION"; helper="Explain why the project is necessary and significant, who may benefit, and why the proposed approach is appropriate without claiming unverified outcomes.";
            suggestions=List.of("Explain the project rationale.","Identify likely beneficiaries.","Avoid unverified outcome claims.");
        } else if(purpose==SectionSemanticPurpose.CUSTOM && (heading.contains("timeline")||heading.contains("schedule"))) {
            refined="PROJECT_TIMELINE"; helper="Present planned activities, durations, dependencies or sprint sequence in a schedule appropriate to the selected project methodology.";
            suggestions=List.of("Use approved activities and durations.","Explain activity dependencies.","Identify milestones.");
        }
        if(refined!=null)return new AcademicSectionGuidanceDto(refined,title,helper,List.of(),List.of(),"Contextual.",proposalGuidanceText,defaultWhatAiUses,suggestions,helper);
        return switch (purpose) {
            case PROBLEM_STATEMENT -> new AcademicSectionGuidanceDto(
                    purpose.name(), title,
                    "Explain the specific problem, deficiency, or challenge that justifies this project or study.",
                    List.of(
                            "Current undesirable situation or operational difficulty",
                            "Affected stakeholders (users, farmers, students, organization, etc.)",
                            "Main shortcomings of existing approaches or current reality",
                            "Desired future situation and specific project/research gap",
                            "Proposed response or system intervention"
                    ),
                    List.of(
                            "Repeating the general domain Background",
                            "Turning the section into a Literature Review",
                            "Unsupported statistical claims without citations",
                            "Claiming proposed system features are already built"
                    ),
                    "Low to moderate. Cite strong evidence establishing the problem exists.",
                    proposalGuidanceText, defaultWhatAiUses,
                    List.of("Keep concise", "Focus on stakeholder problem", "Use strongest evidence only", "Avoid repeating Background", "Emphasize local context"),
                    "Describe the specific problem, affected stakeholders, current situation, desired situation, and the project's proposed response. Keep the section focused and avoid repeating the full Background."
            );

            case BACKGROUND -> new AcademicSectionGuidanceDto(
                    purpose.name(), title,
                    "Provide the domain background, context, and motivation leading to the project.",
                    List.of(
                            "Broader subject and domain landscape",
                            "Key statistics and context evidence",
                            "Geographical or organizational setting",
                            "Progression from general subject to specific project motivation"
                    ),
                    List.of(
                            "Starting the background again midway through the section",
                            "Excessive literature detail better placed in Literature Review",
                            "Irrelevant historical filler"
                    ),
                    "Moderate to high. Support domain background facts and context statistics.",
                    proposalGuidanceText, defaultWhatAiUses,
                    List.of("Establish local context", "Support stats with citations", "Connect domain to project", "Keep progression logical"),
                    "Move from the broader subject to the specific project context. Establish the domain, evidence, local setting, and motivation before introducing the project."
            );

            case SIGNIFICANCE -> new AcademicSectionGuidanceDto(
                    purpose.name(), title,
                    "Explain why the project is worth doing and who will benefit.",
                    List.of(
                            "Practical value to primary stakeholders",
                            "Technical or domain contribution",
                            "Academic or educational value",
                            "Potential societal or economic impact"
                    ),
                    List.of("Exaggerated universal claims", "Citing literature for basic project benefits"),
                    "Low to moderate.",
                    proposalGuidanceText, defaultWhatAiUses,
                    List.of("Emphasize practical value", "Highlight beneficiary groups", "Focus on technical contribution"),
                    "Explain the practical, technical, and academic value of the project. Identify who benefits and why solving this problem matters."
            );

            case OBJECTIVES -> new AcademicSectionGuidanceDto(
                    purpose.name(), title,
                    "State the specific, actionable targets the project will accomplish.",
                    List.of(
                            "Overall aim or core goal",
                            "Numbered specific objectives (e.g., analyze, design, develop, evaluate)",
                            "Clear alignment with the problem and scope"
                    ),
                    List.of("Literature citations for project objectives", "Vague or non-measurable targets"),
                    "Normally NONE. Objectives are authorial project decisions.",
                    proposalGuidanceText, defaultWhatAiUses,
                    List.of("Align with Project Brief", "Use active verbs (Design, Build, Evaluate)", "Keep numbered and concise"),
                    "State the core aim and specific numbered objectives in clear project voice. Objectives derive from the Project Brief and require no literature citations."
            );

            case RESEARCH_QUESTIONS -> new AcademicSectionGuidanceDto(
                    purpose.name(), title,
                    "Present the core questions the project or study will answer.",
                    List.of("Clear interrogative questions", "Direct alignment with specific objectives"),
                    List.of("Attaching citations to research questions", "Introductory prose formatted as questions"),
                    "Normally NONE. Questions derive from problem and objectives.",
                    proposalGuidanceText, defaultWhatAiUses,
                    List.of("Align with objectives", "Ensure interrogative structure", "Keep focused"),
                    "Present the specific research or investigation questions aligned with the project objectives. Do not attach citations to research questions."
            );

            case SCOPE, ORGANIZATION_OF_STUDY -> new AcademicSectionGuidanceDto(
                    purpose.name(), title,
                    "Define the explicit boundaries, coverage, and delimitations of the project.",
                    List.of(
                            "Target user groups and geographical/organizational boundaries",
                            "Core functional components included",
                            "Explicit delimitations and exclusions (what is out of scope)"
                    ),
                    List.of("Unnecessary citations", "Vague boundaries"),
                    "Normally NONE to LOW.",
                    proposalGuidanceText, defaultWhatAiUses,
                    List.of("Define user boundaries", "Specify core inclusions", "State explicit exclusions"),
                    "Define what the project covers (users, functions, location, technologies) and state explicit exclusions."
            );

            case LITERATURE_REVIEW, RELATED_SYSTEMS, RESEARCH_GAP -> new AcademicSectionGuidanceDto(
                    purpose.name(), title,
                    "Synthesize scholarly sources to establish the theoretical and empirical foundation.",
                    List.of(
                            "Thematic synthesis across multiple sources",
                            "Comparison of methods, findings, and context",
                            "Agreements, disagreements, and limitations",
                            "Identified gaps in existing literature"
                    ),
                    List.of("Paper-by-paper summary catalogue", "Citing sources without comparison", "Ignoring context differences"),
                    "HIGH. Every material claim must bind to scholarly references.",
                    proposalGuidanceText, defaultWhatAiUses,
                    List.of("Synthesize thematically", "Compare methodologies", "Highlight research gaps", "Group related citations"),
                    "Synthesize scholarly sources by themes, agreements, disagreements, methods, and gaps. Avoid a paper-by-paper catalogue."
            );

            case METHODOLOGY, POPULATION_SAMPLING, DATA_COLLECTION_METHOD, RESEARCH_INSTRUMENT -> new AcademicSectionGuidanceDto(
                    purpose.name(), title,
                    "Describe the research or software development approach, methods, and procedures.",
                    List.of(
                            "Selected methodology framework (e.g., Agile, System Development Life Cycle, Experimental Design)",
                            "Requirements gathering or data collection procedures",
                            "Design, development, and testing strategy",
                            "Methodological justification"
                    ),
                    List.of("Citing user-approved tech stack (e.g. Spring Boot, React) as if literature selected them", "Fabricating test results"),
                    "SELECTIVE. Cite recognized research methods or instruments.",
                    proposalGuidanceText, defaultWhatAiUses,
                    List.of("Explain the approved design choice.", "Keep procedures reproducible.", "Describe available data collection methods."),
                    "Explain the approved methodology, procedures, and tools. Cite recognized research methods, but state approved technical stack in project voice."
            );

            case SYSTEM_REQUIREMENTS -> new AcademicSectionGuidanceDto(
                    purpose.name(), title,
                    "Detail the functional capabilities and non-functional quality attributes of the system.",
                    List.of(
                            "Functional user capabilities and system inputs/outputs",
                            "Non-functional attributes (security, performance, usability, availability)",
                            "User roles and permissions"
                    ),
                    List.of("Citing literature for project requirements", "Mixing functional and non-functional requirements without structure"),
                    "Usually LOW unless external standards are discussed.",
                    proposalGuidanceText, defaultWhatAiUses,
                    List.of("Group by user roles", "Include non-functional constraints", "Use /table for requirements"),
                    "Detail the functional system requirements and non-functional quality attributes derived from the Project Brief and stakeholder needs."
            );

            case SYSTEM_DESIGN -> new AcademicSectionGuidanceDto(
                    purpose.name(), title,
                    "Present the architectural structure, component interactions, and data model.",
                    List.of(
                            "System architecture pattern (e.g., 3-Tier, Microservices, Client-Server)",
                            "Component interaction and data flow",
                            "Database design / Entity-Relationship schema",
                            "Grounded conceptual diagrams and component descriptions"
                    ),
                    List.of("Manufactured literature citations for standard frameworks", "Describing architecture without visual diagrams"),
                    "LOW.",
                    proposalGuidanceText, defaultWhatAiUses,
                    List.of("Explain architecture layers.", "Explain component responsibilities.", "Describe data flow and external integrations.", "Use the attached architecture reference without inferring hidden components.", "Add a proposed architecture diagram with /diagram.", "Explain approved technology choices."),
                    "Explain the proposed system structure, major components, responsibilities, interactions, data flow and external integration boundaries."
            );

            case IMPLEMENTATION -> new AcademicSectionGuidanceDto(
                    purpose.name(), title,
                    "Describe how the system or project was built using actual codebase facts and evidence.",
                    List.of(
                            "Core module implementation details",
                            "Key algorithms, database queries, or API endpoints",
                            "Actual code snippets or interface screenshots",
                            "Environment setup and tools used"
                    ),
                    List.of("Literature citations", "Describing unbuilt or fabricated features as implemented"),
                    "Normally NONE (PROJECT EVIDENCE REQUIRED).",
                    proposalGuidanceText, defaultWhatAiUses,
                    List.of("Describe built modules", "Explain key code snippets", "Reference actual screenshots"),
                    "Describe actual implementation details based on codebase facts, approved screenshots, and code snippets."
            );

            case TESTING, FINDINGS -> new AcademicSectionGuidanceDto(
                    purpose.name(), title,
                    "Present the actual empirical results, evaluation metrics, or test outcomes.",
                    List.of(
                            "Test cases, execution records, and PASS/FAIL outcomes",
                            "Performance benchmarks or empirical evaluation data",
                            "Use of charts (/chart) or tables (/table) for real numeric data"
                    ),
                    List.of("Literature citations", "Fabricating test results or benchmarking numbers"),
                    "Normally NONE (PROJECT EVIDENCE REQUIRED).",
                    proposalGuidanceText, defaultWhatAiUses,
                    List.of("Present PASS/FAIL test cases", "Use /chart for numeric results", "Use /table for metrics"),
                    "Present actual test outcomes or empirical results using real data, tables, and charts. Do not fill results using literature citations."
            );

            case DISCUSSION -> new AcademicSectionGuidanceDto(
                    purpose.name(), title,
                    "Interpret project results and compare findings against earlier literature.",
                    List.of(
                            "Interpretation of project outcomes in relation to objectives",
                            "Comparison with findings in reviewed literature",
                            "Explanation of unexpected outcomes or practical limitations"
                    ),
                    List.of("Repeating raw results without interpretation", "Ignoring earlier literature"),
                    "MODERATE TO HIGH.",
                    proposalGuidanceText, defaultWhatAiUses,
                    List.of("Compare results with literature", "Address limitations", "Interpret practical implications"),
                    "Interpret project results in light of the research questions and compare findings with prior literature."
            );

            case CONCLUSIONS, RECOMMENDATIONS -> new AcademicSectionGuidanceDto(
                    purpose.name(), title,
                    "Summarize what the project established and offer practical recommendations.",
                    List.of(
                            "Synthesis of core achievements and goal fulfillment",
                            "Practical recommendations for stakeholders",
                            "Suggestions for future research or development"
                    ),
                    List.of("Introducing new literature", "Repeating entire chapters word-for-word"),
                    "Normally LOW or NONE.",
                    proposalGuidanceText, defaultWhatAiUses,
                    List.of("Summarize core achievements", "State recommendations clearly", "Keep concise"),
                    "Synthesize the project's key achievements and present actionable recommendations. Avoid introducing new literature."
            );

            default -> new AcademicSectionGuidanceDto(
                    purpose.name(), title,
                    "Draft body prose for " + title + " aligned with project goals.",
                    List.of("Project-specific facts", "Clear academic structure", "Relevant evidence where applicable"),
                    List.of("Off-topic boilerplate", "Fabricated claims"),
                    "Contextual.",
                    proposalGuidanceText, defaultWhatAiUses,
                    List.of("Keep focused", "Align with project goals", "Use clear transitions"),
                    "Draft clear body prose for " + title + " strictly aligned with project goals and supplied evidence."
            );
        };
    }

    private static String formatName(String name) {
        String[] words = name.toLowerCase().split("_");
        StringBuilder sb = new StringBuilder();
        for (String w : words) {
            if (!w.isBlank()) {
                sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)).append(" ");
            }
        }
        return sb.toString().trim();
    }
}
