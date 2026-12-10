package com.researchassistant.academic.context;

import com.researchassistant.project.dto.ProjectBriefDto;
import com.researchassistant.project.entity.*;
import java.util.*;

/** Detached project knowledge. Template instructions, project decisions and evidence remain distinct. */
public record AcademicProjectContext(UUID workspaceId, UUID projectId, AcademicWorkspaceType workspaceType,
        AcademicProjectType projectType, String documentType, String title, String description,
        Map<String,String> institution, ProjectBriefDto brief, String aim, List<Artifact> objectives,
        List<Artifact> questions, List<Artifact> hypotheses, String problem, String methodology,
        String approvedGap, String template, List<ApprovedContent> approvedContent, EvidenceState evidence,
        List<ProjectDecisionService.Decision> decisions) {
    public AcademicProjectContext(UUID workspaceId,UUID projectId,AcademicWorkspaceType workspaceType,AcademicProjectType projectType,String documentType,String title,String description,Map<String,String> institution,ProjectBriefDto brief,String aim,List<Artifact> objectives,List<Artifact> questions,List<Artifact> hypotheses,String problem,String methodology,String approvedGap,String template,List<ApprovedContent> approvedContent,EvidenceState evidence){this(workspaceId,projectId,workspaceType,projectType,documentType,title,description,institution,brief,aim,objectives,questions,hypotheses,problem,methodology,approvedGap,template,approvedContent,evidence,List.of());}
    public record Artifact(UUID id, String text, UUID objectiveId) {}
    public record ApprovedContent(UUID id, String purpose, String heading, String text) {}
    public record EvidenceState(long implementationRecords, long testRecords, long resultRecords, long reviewedFindings,
            List<String> results,List<String> implementation,List<String> tests) {
        public EvidenceState(long implementationRecords,long testRecords,long resultRecords,long reviewedFindings) {this(implementationRecords,testRecords,resultRecords,reviewedFindings,List.of(),List.of(),List.of());}
        public boolean resultsAvailable() { return resultRecords > 0 || reviewedFindings > 0; }
    }
    public AcademicProjectContext excludingSection(UUID sectionId) {
        if(sectionId==null)return this;
        return new AcademicProjectContext(workspaceId,projectId,workspaceType,projectType,documentType,title,description,institution,brief,aim,objectives,questions,hypotheses,problem,methodology,approvedGap,template,approvedContent.stream().filter(s->!s.id().equals(sectionId)).toList(),evidence,decisions);
    }
    public AcademicProjectContext {
        institution=Collections.unmodifiableMap(new LinkedHashMap<>(institution));
        objectives=List.copyOf(objectives); questions=List.copyOf(questions); hypotheses=List.copyOf(hypotheses);
        approvedContent=List.copyOf(approvedContent);
        decisions=decisions==null?List.of():List.copyOf(decisions);
    }
}
