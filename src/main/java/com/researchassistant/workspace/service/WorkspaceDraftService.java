package com.researchassistant.workspace.service;

import com.researchassistant.identity.entity.User;
import com.researchassistant.workspace.dto.WorkspaceDraftDto;
import com.researchassistant.workspace.entity.WorkspaceDraft;
import com.researchassistant.workspace.repository.WorkspaceDraftRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkspaceDraftService {

    private final WorkspaceDraftRepository draftRepository;

    public WorkspaceDraftService(WorkspaceDraftRepository draftRepository) {
        this.draftRepository = draftRepository;
    }

    @Transactional(readOnly = true)
    public WorkspaceDraftDto getDraft(User user) {
        return draftRepository.findByUser(user)
                .map(WorkspaceDraftDto::from)
                .orElse(null);
    }

    @Transactional
    public WorkspaceDraftDto saveDraft(User user, WorkspaceDraftDto request) {
        WorkspaceDraft draft = draftRepository.findByUser(user)
                .orElseGet(() -> {
                    WorkspaceDraft d = new WorkspaceDraft();
                    d.setUser(user);
                    return d;
                });

        draft.setWorkspaceType(request.workspaceType());
        draft.setTitle(request.title());
        draft.setProjectType(request.projectType());
        draft.setDocumentType(request.documentType());
        draft.setDescription(request.description());
        draft.setProblem(request.problem());
        draft.setProposedSolution(request.proposedSolution());
        draft.setLocation(request.location());
        draft.setInstitution(request.institution());
        draft.setDepartment(request.department());
        draft.setProgramme(request.programme());
        draft.setCitationStyle(request.citationStyle());
        draft.setCurrentStep(request.currentStep() > 0 ? request.currentStep() : 1);
        draft.setDraftDataJson(request.draftDataJson());
        draft.setUploadedGuidelineFileId(request.uploadedGuidelineFileId());

        return WorkspaceDraftDto.from(draftRepository.save(draft));
    }

    @Transactional
    public void discardDraft(User user) {
        draftRepository.deleteByUser(user);
    }
}
