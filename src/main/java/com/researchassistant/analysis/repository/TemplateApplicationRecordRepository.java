package com.researchassistant.analysis.repository;

import com.researchassistant.analysis.entity.TemplateApplicationRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TemplateApplicationRecordRepository extends JpaRepository<TemplateApplicationRecord, UUID> {
    List<TemplateApplicationRecord> findAllByProjectIdOrderByAppliedAtDesc(UUID projectId);
}
