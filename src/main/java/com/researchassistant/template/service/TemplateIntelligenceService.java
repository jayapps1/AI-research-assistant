package com.researchassistant.template.service;

import com.researchassistant.template.dto.TemplateIntelligence.*;
import com.researchassistant.analysis.entity.*;
import com.researchassistant.analysis.repository.*;
import com.researchassistant.project.entity.*;
import com.researchassistant.project.service.ProjectAuthorizationService;
import com.researchassistant.project.repository.ResearchProjectRepository;
import com.researchassistant.methodology.repository.MethodologyRepository;
import com.researchassistant.identity.entity.User;
import com.researchassistant.common.exception.ResourceNotFoundException;
import com.researchassistant.cache.CacheInvalidationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
@Transactional(readOnly = true)
public class TemplateIntelligenceService {
    private final ProjectAuthorizationService authorization;
    private final ResearchReportTemplateRepository templates;
    private final ResearchReportRepository reports;
    private final ResearchReportSectionRepository sections;
    private final ResearchReportChapterRepository chapters;
    private final ResearchProjectRepository projects;
    private final MethodologyRepository methodologies;
    private final CacheInvalidationService cache;
    public TemplateIntelligenceService(ProjectAuthorizationService authorization, ResearchReportTemplateRepository templates,
        ResearchReportRepository reports, ResearchReportSectionRepository sections, ResearchReportChapterRepository chapters,
        ResearchProjectRepository projects, MethodologyRepository methodologies, CacheInvalidationService cache) {
        this.authorization=authorization; this.templates=templates; this.reports=reports; this.sections=sections;
        this.chapters=chapters; this.projects=projects; this.methodologies=methodologies; this.cache=cache;
    }
    public static <T> List<T> list(List<T> values) { return values == null ? List.of() : values; }
    public List<Recommendation> recommendations(UUID projectId, User user) {
        var project=authorization.requireProjectViewer(projectId,user).project();
        String design=design(projectId);
        return templates.findAll().stream().filter(ResearchReportTemplate::isSystemTemplate)
            .map(t -> score(t,project,design)).sorted(Comparator.comparingInt(Recommendation::compatibilityScore).reversed()
                .thenComparing(Recommendation::templateName)).toList();
    }
    public Recommendation compatibility(UUID projectId, UUID templateId, User user) {
        var project=authorization.requireProjectViewer(projectId,user).project();
        return score(template(templateId),project,design(projectId));
    }
    private ResearchReportTemplate template(UUID id) {
        // Legacy custom templates have no ownership metadata: never expose them through this API.
        return templates.findById(id).filter(ResearchReportTemplate::isSystemTemplate)
            .orElseThrow(() -> new ResourceNotFoundException("Published report template not found."));
    }
    public static Recommendation score(ResearchReportTemplate t, ResearchProject p, String methodology) {
        var profile=t.getIntelligenceProfile();
        List<String> matches=new ArrayList<>(), warnings=new ArrayList<>(), missing=new ArrayList<>();
        List<AcademicWorkspaceType> ws=profile == null ? List.of() : list(profile.supportedWorkspaceTypes());
        if (ws.isEmpty() && t.getSupportedWorkspaceTypes()!=null) {
            ws=Arrays.stream(t.getSupportedWorkspaceTypes().split("[,\\s]+"))
                .filter(v -> !v.isBlank()).map(AcademicWorkspaceType::valueOf).toList();
        }
        var pt=profile == null ? List.<AcademicProjectType>of() : list(profile.supportedProjectTypes());
        int points=match("Workspace",p.getWorkspaceType(),ws,25,matches,warnings,missing);
        points+=match("Project type",p.getAcademicProjectType(),pt,25,matches,warnings,missing);
        points+=match("Research type",p.getResearchType(),profile==null?List.of():profile.supportedResearchTypes(),10,matches,warnings,missing);
        points+=match("Methodology",methodology,profile==null?List.of():profile.supportedMethodologies(),10,matches,warnings,missing);
        points+=match("Institution",p.getInstitution(),profile==null?List.of():profile.supportedInstitutions(),5,matches,warnings,missing);
        points+=match("Department",p.getDepartment(),profile==null?List.of():profile.supportedDepartments(),5,matches,warnings,missing);
        points+=match("Programme",p.getProgramme(),profile==null?List.of():profile.supportedProgrammes(),5,matches,warnings,missing);
        ResearchReportType doc=profile!=null && profile.documentType()!=null?profile.documentType():t.getType();
        points+=match("Final document",desiredDocument(p),List.of(doc),10,matches,warnings,missing);
        points+=match("Stage",p.getStatus()==null?null:p.getStatus().name(),profile==null?List.of():profile.supportedStages(),5,matches,warnings,missing);
        return new Recommendation(t.getId(),t.getName(),Math.max(0,Math.min(100,points)),warnings.isEmpty() && points>=25,
            matches,warnings,missing,ws,pt,doc);
    }
    private static int match(String field,Object actual,List<?> supported,int weight,List<String> matches,List<String> warnings,List<String> missing) {
        if (actual==null || actual.toString().isBlank() || "UNSPECIFIED".equals(actual.toString()) || list(supported).isEmpty()) {
            missing.add(field+" compatibility could not be fully determined."); return 0;
        }
        if (supported.stream().anyMatch(v -> CompatibilityNames.canonical(field,v.toString()).equals(CompatibilityNames.canonical(field,actual.toString())))) {
            matches.add(field+": "+actual); return weight;
        }
        warnings.add(field+" mismatch: project is "+actual+"; template supports "+supported+"."); return -weight;
    }
    public static ResearchReportType desiredDocument(ResearchProject project) {
        if(project.getWorkspaceType()==null)return null;
        return switch(project.getWorkspaceType()) {
            case COURSEWORK -> ResearchReportType.COURSEWORK_REPORT;
            case ACADEMIC_PROJECT -> ResearchReportType.FINAL_PROJECT_REPORT;
            case ACADEMIC_RESEARCH -> ResearchReportType.RESEARCH_REPORT;
        };
    }
    private String design(UUID projectId) {
        return methodologies.findAllByProjectIdOrderByRevisionNumberDesc(projectId).stream().findFirst()
            .map(m -> m.getDesignType().name()).orElse(null);
    }
    public Workflow workflow(UUID projectId,User user) {
        var p=authorization.requireProjectViewer(projectId,user).project();
        var t=p.getReportTemplate();
        boolean active=p.getActiveTemplateSource()==TemplateSource.SKILITE_DEFAULT && t!=null;
        var profile=active?t.getIntelligenceProfile():null;
        String workflowDesign=methodologies.findAllByProjectIdOrderByRevisionNumberDesc(projectId).stream().findFirst()
            .map(m -> m.getApproach().name()+" / "+m.getDesignType().name()).orElse(null);
        return new Workflow(projectId,p.getWorkspaceType(),p.getAcademicProjectType(),active?t.getId():null,
            active?t.getName():"Custom / uploaded template",p.getStatus().name(),workflowDesign,
            com.researchassistant.projectwork.ProjectWorkflowDefinitions.resolve(p,profile,workflowDesign),profile==null?List.of():list(profile.sections()),
            profile==null?List.of("Template intelligence metadata is unavailable; conservative project-type workflow defaults are being used."):List.of());
    }
    public Impact preview(UUID projectId,UUID templateId,User user) {
        var p=authorization.requireProjectViewer(projectId,user).project();
        var t=template(templateId);
        var existing=reports.findFirstByProjectIdOrderByUpdatedAtDesc(projectId)
            .map(r -> sections.findAllByChapterReportId(r.getId())).orElse(List.of());
        var added=new ArrayList<String>(); var conflicts=new ArrayList<String>();
        for(var target: requirements(t)) {
            var candidates=existing.stream().filter(s -> same(s,target)).toList();
            if (candidates.isEmpty() && target.required()) added.add(target.heading());
            if (candidates.size()>1) conflicts.add(target.heading()+": multiple existing sections; review mapping.");
        }
        conflicts.addAll(score(t,p,design(projectId)).warnings());
        if(p.getActiveGuideline()!=null) conflicts.add("Uploaded guideline authority will be replaced; existing sections remain available for review.");
        return new Impact(templateId,p.getReportTemplate()==null?"Custom / uploaded template":p.getReportTemplate().getName(),
            t.getName(),added,existing.stream().map(ResearchReportSection::getHeading).toList(),conflicts,
            "All existing chapters, sections, content, figures, evidence, citations and revision history are preserved. No content is deleted or regenerated.");
    }
    private static boolean same(ResearchReportSection s,Section target) {
        // Exact headings are safe; semantic-only matches may be ambiguous (e.g. architecture and database).
        return CompatibilityNames.normalized(s.getHeading()).equals(CompatibilityNames.normalized(target.heading()))
            || (s.getSemanticPurpose()!=null && s.getSemanticPurpose()==target.semanticPurpose()
                && s.getChapter()!=null && CompatibilityNames.normalized(s.getChapter().getTitle()).equals(CompatibilityNames.normalized(target.chapterTitle()))
                && s.getSemanticPurpose()!=SectionSemanticPurpose.SYSTEM_DESIGN);
    }
    private static List<Section> requirements(ResearchReportTemplate t) {
        return t.getIntelligenceProfile()==null?List.of():list(t.getIntelligenceProfile().sections());
    }
    @Transactional
    public Impact apply(UUID projectId,UUID templateId,User user) {
        var p=authorization.requireProjectEditor(projectId,user).project();
        var t=template(templateId);
        if (t.getIntelligenceProfile()==null) throw new IllegalArgumentException("Template has no structured application metadata; use its existing template review flow.");
        var impact=preview(projectId,templateId,user);
        var report=reports.findFirstByProjectIdOrderByUpdatedAtDesc(projectId);
        if(report.isPresent()) {
            var r=reports.findByIdForUpdate(report.get().getId()).orElseThrow();
            var existing=new ArrayList<>(sections.findAllByChapterReportId(r.getId()));
            var existingChapters=new ArrayList<>(chapters.findAllByReportIdOrderByDisplayOrderAsc(r.getId()));
            for (var section : existing) {
                if (section.isSystemDefined() && requirements(t).stream().noneMatch(target -> same(section,target))) {
                    section.setRequired(false);
                    section.setRequirementLevel(SectionRequirementLevel.OPTIONAL);
                    sections.save(section);
                }
            }
            for(var target:requirements(t)) {
                var matched=existing.stream().filter(s -> same(s,target)).toList();
                if(!matched.isEmpty()) {
                    if (matched.size()==1) {
                        var section=matched.getFirst();
                        section.setRequired(target.required());
                        section.setRequirementLevel(target.required()?SectionRequirementLevel.REQUIRED:SectionRequirementLevel.OPTIONAL);
                        section.setSemanticPurpose(target.semanticPurpose());
                        if(target.generationPolicy()!=null) section.setGenerationPolicy(target.generationPolicy());
                        sections.save(section);
                    }
                    continue;
                }
                if(!target.required()) continue;
                var chapter=existingChapters.stream().filter(c -> c.getTitle().equalsIgnoreCase(target.chapterTitle())).findFirst().orElseGet(() -> {
                    var c=new ResearchReportChapter(); c.setReport(r); c.setTitle(target.chapterTitle());
                    c.setDisplayOrder(existingChapters.stream().mapToInt(ResearchReportChapter::getDisplayOrder).max().orElse(0)+1);
                    c=chapters.save(c); existingChapters.add(c); return c;
                });
                var s=new ResearchReportSection(); s.setChapter(chapter); s.setHeading(target.heading());
                s.setSemanticPurpose(target.semanticPurpose()); s.setGenerationPolicy(target.generationPolicy());
                s.setRequired(true); s.setRequirementLevel(SectionRequirementLevel.REQUIRED); s.setSystemDefined(true);
                s.setDisplayOrder(existing.stream().filter(v -> v.getChapter()==chapter).mapToInt(ResearchReportSection::getDisplayOrder).max().orElse(0)+1);
                s.setCreatedBy(user); existing.add(sections.save(s));
            }
            r.setTemplate(t); r.setActiveGuideline(null); r.setActiveTemplateSource(TemplateSource.SKILITE_DEFAULT);
            r.setActiveTemplateVersion(r.getActiveTemplateVersion()+1); r.setRevisionNumber(r.getRevisionNumber()+1); reports.save(r);
        }
        p.setReportTemplate(t); p.setActiveGuideline(null); p.setActiveTemplateSource(TemplateSource.SKILITE_DEFAULT);
        p.setActiveTemplateVersion(p.getActiveTemplateVersion()+1); projects.save(p); cache.evictProjectMetadata(projectId);
        return impact;
    }
}
