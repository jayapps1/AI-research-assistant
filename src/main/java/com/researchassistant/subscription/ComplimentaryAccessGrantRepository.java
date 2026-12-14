package com.researchassistant.subscription;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public interface ComplimentaryAccessGrantRepository extends JpaRepository<ComplimentaryAccessGrant, UUID> {
    @Query("""
            select g from ComplimentaryAccessGrant g join fetch g.plan
            where (g.workspace.id = :workspaceId or (g.scope=com.researchassistant.subscription.ComplimentaryGrantScope.USER and g.user.id=(select w.owner.id from Workspace w where w.id=:workspaceId)))
              and g.status in (com.researchassistant.subscription.ComplimentaryAccessStatus.ACTIVE,com.researchassistant.subscription.ComplimentaryAccessStatus.SCHEDULED)
              and g.startsAt <= :now
              and (g.expiresAt is null or g.expiresAt > :now)
              and g.revokedAt is null
              and g.plan is not null
            order by coalesce(g.plan.tierRank,2147483647) desc,g.createdAt desc
            """)
    List<ComplimentaryAccessGrant> findActiveWorkspacePlanGrants(@Param("workspaceId") UUID workspaceId, @Param("now") OffsetDateTime now);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths={"plan","user","workspace","grantedBy","revokedBy"})
    Page<ComplimentaryAccessGrant> findAllByOrderByCreatedAtDesc(Pageable pageable);
    @Override @org.springframework.data.jpa.repository.EntityGraph(attributePaths={"plan","user","workspace","grantedBy","revokedBy"})
    java.util.Optional<ComplimentaryAccessGrant> findById(UUID id);
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths={"plan","user","workspace","grantedBy","revokedBy"})
    @Query("select g from ComplimentaryAccessGrant g where (:status is null or g.status=:status) and (:type is null or g.type=:type) order by g.createdAt desc")
    Page<ComplimentaryAccessGrant> filter(ComplimentaryAccessStatus status,ComplimentaryAccessType type,Pageable pageable);
}
