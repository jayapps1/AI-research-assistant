package com.researchassistant.reference.service;

import com.researchassistant.reference.dto.ReferenceDtos.*;
import com.researchassistant.reference.entity.*;
import com.researchassistant.reference.repository.*;
import com.researchassistant.project.entity.ResearchProjectStatus;
import com.researchassistant.project.service.ProjectAuthorizationService;
import com.researchassistant.identity.entity.User;
import com.researchassistant.cache.*;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;

/** Project-local mutation boundary. Global bibliographic identities may be shared. */
@Service
public class ProjectReferenceLifecycleService {
    private final ProjectReferenceRepository projects;
    private final ReferenceEntryRepository entries;
    private final ReferenceAuthorRepository authors;
    private final ReferenceDuplicateDetectionService duplicates;
    private final ReferenceCanonicalCleanupService cleanup;
    private final ProjectAuthorizationService authorization;
    private final JdbcTemplate jdbc;
    private final EntityManager entities;
    @org.springframework.beans.factory.annotation.Autowired
    private com.researchassistant.reference.metadata.ReferenceMetadataAssessmentService metadata;
    @org.springframework.beans.factory.annotation.Autowired private com.researchassistant.reference.metadata.ReferenceIdentityService identities;
    public ProjectReferenceLifecycleService(ProjectReferenceRepository projects,ReferenceEntryRepository entries,
            ReferenceAuthorRepository authors,ReferenceDuplicateDetectionService duplicates,ReferenceCanonicalCleanupService cleanup,
            ProjectAuthorizationService authorization,JdbcTemplate jdbc,EntityManager entities) {
        this.projects=projects;this.entries=entries;this.authors=authors;this.duplicates=duplicates;
        this.cleanup=cleanup;this.authorization=authorization;this.jdbc=jdbc;this.entities=entities;
    }
    public void requireAvailable(UUID projectId,User user,boolean edit) {
        var context=edit?authorization.requireProjectEditor(projectId,user):authorization.requireProjectViewer(projectId,user);
        if(context.project().getStatus()==ResearchProjectStatus.TRASHED)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Restore this project before accessing its references.");
    }
    public ProjectReference resolve(UUID id,User user,boolean edit) {
        var direct=projects.findById(id);
        if(direct.isPresent()) {requireAvailable(direct.get().getProject().getId(),user,edit);return direct.get();}
        // Legacy canonical IDs are accepted only when exactly one usable, authorized association exists.
        var accessible=new ArrayList<ProjectReference>();
        for(var link:projects.findAllByReferenceId(id))try {
            requireAvailable(link.getProject().getId(),user,edit);accessible.add(link);
        }catch(com.researchassistant.common.exception.ResourceNotFoundException|com.researchassistant.project.exception.ProjectAccessDeniedException
                |com.researchassistant.workspace.exception.WorkspaceAccessDeniedException|ResponseStatusException ignored) { }
        if(accessible.size()>1)throw new ResponseStatusException(HttpStatus.CONFLICT,"Reference belongs to multiple projects. Use its projectReferenceId.");
        if(accessible.isEmpty())throw new com.researchassistant.common.exception.ResourceNotFoundException("Reference not found.");
        return accessible.getFirst();
    }
    /** Copy on edit so one project's metadata corrections cannot rewrite another project's record. */
    public ReferenceEntry isolateForEdit(ProjectReference link) {
        ReferenceEntry original=link.getReference();
        entries.findByIdForUpdate(original.getId()).orElseThrow();
        if(projects.countByReferenceId(original.getId())<=1)return original;
        var copy=new ReferenceEntry();
        org.springframework.beans.BeanUtils.copyProperties(original,copy,"id","createdAt","updatedAt");
        copy=entries.saveAndFlush(copy);
        for(var author:authors.findAllByReferenceIdOrderByDisplayOrderAsc(original.getId())) {
            var cloned=new ReferenceAuthor();org.springframework.beans.BeanUtils.copyProperties(author,cloned,"id","reference");
            cloned.setReference(copy);authors.save(cloned);
        }
        jdbc.update("insert into reference_identifiers(id,reference_id,identifier_type,identifier_value,normalized_value) select gen_random_uuid(),?,identifier_type,identifier_value,normalized_value from reference_identifiers where reference_id=?",copy.getId(),original.getId());
        jdbc.update("insert into reference_metadata_fields(reference_id,field_name,source,confirmed_by,updated_at,confidence,verification_state,value_json) select ?,field_name,source,confirmed_by,updated_at,confidence,verification_state,value_json from reference_metadata_fields where reference_id=?",copy.getId(),original.getId());
        rebind(link.getProject().getId(),original.getId(),copy.getId(),link.getId(),link.getId());
        link.setReference(copy);projects.saveAndFlush(link);
        return copy;
    }
    @Transactional
    @CacheEvict(cacheNames=AppCacheNames.FORMATTED_CITATIONS,allEntries=true)
    public MergeReferencesResult merge(UUID projectId,User user,MergeReferencesRequest request) {
        requireAvailable(projectId,user,true);
        if(!request.confirmed())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Confirm the irreversible reference merge.");
        jdbc.queryForObject("select id from research_projects where id=? for update",UUID.class,projectId);
        var links=projects.findAllByProjectId(projectId);
        var survivor=links.stream().filter(p->p.getId().equals(request.survivorProjectReferenceId())&&p.getStatus()==ProjectReferenceStatus.ACTIVE).findFirst()
                .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Surviving project reference not found."));
        Set<UUID> ids=new LinkedHashSet<>(request.redundantProjectReferenceIds());
        if(ids.isEmpty()||ids.contains(survivor.getId()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Select distinct redundant references.");
        var redundant=links.stream().filter(p->ids.contains(p.getId())&&p.getStatus()==ProjectReferenceStatus.ACTIVE).toList();
        if(redundant.size()!=ids.size())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"A reference is not in this project.");
        var locked=new ArrayList<ProjectReference>(redundant);locked.add(survivor);
        locked.stream().sorted(Comparator.comparing(p->p.getReference().getId())).forEach(p->entities.refresh(p.getReference(),jakarta.persistence.LockModeType.PESSIMISTIC_WRITE));
        for(var link:redundant)if(duplicates.match(survivor.getReference(),link.getReference())==null)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"References no longer match. Check duplicates again.");
        if(identities!=null)for(var link:redundant){identities.protect(survivor,metadata.values(link.getReference()));identities.protect(link,metadata.values(survivor.getReference()));}
        this.metadata.seed(survivor.getReference());
        ReferenceEntry metadata=isolateForEdit(survivor);
        for(var link:redundant)fillMissing(metadata,link.getReference());
        entries.saveAndFlush(metadata);
        // Reassess copied fields with their original provenance; merging is not independent verification.
        authors.flush();
        metadata.setMetadataStatus(this.metadata.assess(metadata).status());
        metadata.setMetadataReviewStatus(metadata.getMetadataStatus().name());
        int usages=0;
        for(var link:redundant) {
            survivor.setAvailableForResearchAi(survivor.isAvailableForResearchAi()&&link.isAvailableForResearchAi());
            survivor.setAvailableForCitation(survivor.isAvailableForCitation()&&link.isAvailableForCitation());
            usages+=rebind(projectId,link.getReference().getId(),survivor.getReference().getId(),link.getId(),survivor.getId());
        }
        projects.saveAndFlush(survivor);
        var retired=redundant.stream().map(p->p.getReference().getId()).toList();
        projects.deleteAll(redundant);projects.flush();
        cleanup.deleteUnreferenced(retired);
        entities.clear();
        return new MergeReferencesResult(survivor.getId(),redundant.size(),usages);
    }
    private void fillMissing(ReferenceEntry target,ReferenceEntry donor) {
        metadata.seed(donor);var origins=metadata.provenance(donor.getId());
        var to=new org.springframework.beans.BeanWrapperImpl(target);
        var from=new org.springframework.beans.BeanWrapperImpl(donor);
        for(String property:List.of("title","containerTitle","publicationYear","publicationMonth","publicationDay","volume","issue","pages","publisher","publisherPlace","edition","institution","conferenceName","abstractText","languageCode","doi","normalizedDoi","url","isbn","issn","pmid","arxivId")) {
            Object current=to.getPropertyValue(property),incoming=from.getPropertyValue(property);
            if((current==null||current instanceof String s&&s.isBlank())&&incoming!=null) {
                to.setPropertyValue(property,incoming);
                String field=property.equals("publicationYear")?"year":property;
                if(origins.containsKey(field))metadata.record(target.getId(),List.of(field),origins.get(field),null);
            }
        }
        if(authors.findAllByReferenceIdOrderByDisplayOrderAsc(target.getId()).isEmpty())for(var author:authors.findAllByReferenceIdOrderByDisplayOrderAsc(donor.getId())) {
            var cloned=new ReferenceAuthor();org.springframework.beans.BeanUtils.copyProperties(author,cloned,"id","reference");cloned.setReference(target);authors.save(cloned);
            metadata.record(target.getId(),List.of("authors"),origins.getOrDefault("authors","PDF_EXTRACTION"),null);
        }
        jdbc.update("""
                insert into reference_identifiers(id,reference_id,identifier_type,identifier_value,normalized_value)
                select gen_random_uuid(),?,i.identifier_type,i.identifier_value,i.normalized_value from reference_identifiers i
                where i.reference_id=? and not exists(select 1 from reference_identifiers x where x.reference_id=? and x.identifier_type=i.identifier_type and x.identifier_value=i.identifier_value)
                """,target.getId(),donor.getId(),target.getId());
    }
    private int rebind(UUID projectId,UUID oldReference,UUID newReference,UUID oldLink,UUID newLink) {
        int usages=jdbc.update("""
                update research_report_citations c set reference_id=?,project_reference_id=?
                from research_report_sections s join research_report_chapters ch on ch.id=s.chapter_id
                join research_reports r on r.id=ch.report_id
                where c.section_id=s.id and r.project_id=? and (c.project_reference_id=? or c.reference_id=?)
                """,newReference,newLink,projectId,oldLink,oldReference);
        jdbc.update("update reference_source_links l set reference_id=? from documents d where d.id=l.document_id and d.project_id=? and l.reference_id=?",newReference,projectId,oldReference);
        jdbc.update("update conversation_sources s set project_reference_id=? from conversations c where c.id=s.conversation_id and c.project_id=? and s.project_reference_id=?",newLink,projectId,oldLink);
        jdbc.update("update reference_import_items i set duplicate_reference_id=? from reference_import_jobs j where j.id=i.import_job_id and j.project_id=? and i.duplicate_reference_id=?",newReference,projectId,oldReference);
        jdbc.update("update project_reference_aliases set survivor_project_reference_id=? where project_id=? and survivor_project_reference_id=?",newLink,projectId,oldLink);
        jdbc.update("update reference_metadata_proposals set project_reference_id=? where project_id=? and project_reference_id=?",newLink,projectId,oldLink);
        // Explicit reference merges retain candidate evidence and correction history on the survivor.
        jdbc.update("update reference_doi_candidates set project_reference_id=? where project_id=? and project_reference_id=?",newLink,projectId,oldLink);
        jdbc.update("update reference_metadata_corrections set project_reference_id=? where project_id=? and project_reference_id=?",newLink,projectId,oldLink);
        for(UUID alias:new LinkedHashSet<>(List.of(oldReference,oldLink)))if(!alias.equals(newLink))jdbc.update("""
                insert into project_reference_aliases(project_id,alias_id,survivor_project_reference_id) values(?,?,?)
                on conflict(project_id,alias_id) do update set survivor_project_reference_id=excluded.survivor_project_reference_id
                """,projectId,alias,newLink);
        return usages;
    }
    public long usageCount(ProjectReference link) {
        UUID projectId=link.getProject().getId();
        long citations=jdbc.queryForObject("""
                select count(*) from research_report_citations c join research_report_sections s on s.id=c.section_id
                join research_report_chapters ch on ch.id=s.chapter_id join research_reports r on r.id=ch.report_id
                where r.project_id=? and (c.project_reference_id=? or c.reference_id=?)
                """,Long.class,projectId,link.getId(),link.getReference().getId());
        long bindings=jdbc.queryForObject("""
                select count(*) from research_report_sections s join research_report_chapters ch on ch.id=s.chapter_id
                join research_reports r on r.id=ch.report_id where r.project_id=?
                and (position(? in coalesce(s.content_json,'')||coalesce(s.content,''))>0 or position(? in coalesce(s.content_json,'')||coalesce(s.content,''))>0)
                """,Long.class,projectId,link.getId().toString(),link.getReference().getId().toString());
        long evidence=jdbc.queryForObject("select count(*) from reference_source_links l join documents d on d.id=l.document_id where d.project_id=? and l.reference_id=?",Long.class,projectId,link.getReference().getId());
        return citations+bindings+evidence;
    }
}
