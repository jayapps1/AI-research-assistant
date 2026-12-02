package com.researchassistant.analysis.repository;

import com.researchassistant.analysis.entity.RecoveredReportSection;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface RecoveredReportSectionRepository extends JpaRepository<RecoveredReportSection, UUID> {
    List<RecoveredReportSection> findAllByProjectIdAndStatusOrderByCreatedAtDesc(UUID projectId, String status);
    List<RecoveredReportSection> findAllByReportIdAndStatusOrderByCreatedAtDesc(UUID reportId, String status);
    long countByProjectIdAndStatus(UUID projectId, String status);
}
