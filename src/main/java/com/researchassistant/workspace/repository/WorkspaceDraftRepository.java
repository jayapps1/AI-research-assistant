package com.researchassistant.workspace.repository;

import com.researchassistant.identity.entity.User;
import com.researchassistant.workspace.entity.WorkspaceDraft;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface WorkspaceDraftRepository extends JpaRepository<WorkspaceDraft, UUID> {
    Optional<WorkspaceDraft> findByUser(User user);
    void deleteByUser(User user);
}
