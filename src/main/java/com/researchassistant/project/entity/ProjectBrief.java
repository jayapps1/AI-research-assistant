package com.researchassistant.project.entity;
import jakarta.persistence.*;
import lombok.*;
@Embeddable @Getter @Setter @NoArgsConstructor
public class ProjectBrief {
@ElementCollection
@CollectionTable(name="project_brief_items", joinColumns=@JoinColumn(name="project_id"))
@OrderColumn(name="display_order")
private java.util.List<ProjectBriefItem> items = new java.util.ArrayList<>();
@Enumerated(EnumType.STRING)
@Column(name="brief_development_type", length=40)
private DevelopmentType developmentType;
@Column(name="brief_problem_being_addressed", columnDefinition="TEXT")
private String problemBeingAddressed;
@Column(name="brief_proposed_solution", columnDefinition="TEXT")
private String proposedSolution;
@Column(name="brief_target_users", columnDefinition="TEXT")
private String targetUsers;
@Column(name="brief_core_features", columnDefinition="TEXT")
private String coreFeatures;
@Column(name="brief_scope", columnDefinition="TEXT")
private String scope;
@Column(name="brief_project_context", columnDefinition="TEXT")
private String projectContext;
@Column(name="brief_expected_output", columnDefinition="TEXT")
private String expectedOutput;
}
