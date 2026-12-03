package com.researchassistant.project.dto;
import jakarta.validation.constraints.Size;
import com.researchassistant.project.entity.*;
public record ProjectBriefDto(
DevelopmentType developmentType,
@Size(max=5000) String problemBeingAddressed,
@Size(max=5000) String proposedSolution,
@Size(max=5000) String targetUsers,
@Size(max=5000) String coreFeatures,
@Size(max=5000) String scope,
@Size(max=5000) String projectContext,
@Size(max=5000) String expectedOutput) {
public ProjectBrief toValue() { var v = new ProjectBrief();
v.setDevelopmentType(developmentType);
v.setProblemBeingAddressed(problemBeingAddressed);
v.setProposedSolution(proposedSolution);
v.setTargetUsers(targetUsers);
v.setCoreFeatures(coreFeatures);
v.setScope(scope);
v.setProjectContext(projectContext);
v.setExpectedOutput(expectedOutput);
return v; }
public static ProjectBriefDto from(ProjectBrief v) { return v == null ? null : new ProjectBriefDto(v.getDevelopmentType(),v.getProblemBeingAddressed(),v.getProposedSolution(),v.getTargetUsers(),v.getCoreFeatures(),v.getScope(),v.getProjectContext(),v.getExpectedOutput()); }
}
