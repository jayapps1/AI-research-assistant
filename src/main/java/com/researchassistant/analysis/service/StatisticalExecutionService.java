package com.researchassistant.analysis.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.analysis.entity.*;
import com.researchassistant.analysis.repository.*;
import com.researchassistant.analysis.dto.AnalysisDtos.AnalysisResultResponse;
import com.researchassistant.dataset.model.ResearchDataset;
import com.researchassistant.identity.entity.User;
import com.researchassistant.project.service.ProjectAuthorizationService;
import com.researchassistant.common.enums.ContentOrigin;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.*;
import java.time.OffsetDateTime;

@Service
public class StatisticalExecutionService {
 private final AnalysisRunRepository runs; private final AnalysisResultRepository results;
 private final DatasetRevisionService revisions; private final StatisticalAnalysisService statistics;
 private final ProjectAuthorizationService authorization; private final JdbcTemplate jdbc;
 @jakarta.persistence.PersistenceContext private jakarta.persistence.EntityManager entities;
 private final ObjectMapper mapper=new ObjectMapper();
 public StatisticalExecutionService(AnalysisRunRepository runs,AnalysisResultRepository results,DatasetRevisionService revisions,StatisticalAnalysisService statistics,ProjectAuthorizationService authorization,JdbcTemplate jdbc){this.runs=runs;this.results=results;this.revisions=revisions;this.statistics=statistics;this.authorization=authorization;this.jdbc=jdbc;}
 private AnalysisRun authorized(UUID id,User user,boolean edit){var run=runs.findById(id).orElseThrow(()->new IllegalArgumentException("Analysis run not found"));if(edit)authorization.requireProjectEditor(run.getProject().getId(),user);else authorization.requireProjectViewer(run.getProject().getId(),user);StatisticalAnalysisService.require((run.getDataset()==null||run.getDataset().getProject().getId().equals(run.getProject().getId())),"Dataset/project mismatch");return run;}
 @Transactional
 public AnalysisResultResponse execute(UUID id,User user){
  entities.flush();
  jdbc.queryForList("SELECT id FROM analysis_runs WHERE id=? FOR UPDATE",id);
  var run=authorized(id,user,true);StatisticalAnalysisService.require(run.getStatus()==AnalysisRun.Status.PLANNED,"Only a planned run can execute; create a new plan to re-run");
  StatisticalAnalysisService.require(run.getDataset()!=null,"A dataset is required for statistical execution");
  StatisticalAnalysisService.require(run.getDataset().getStatus()==ResearchDataset.Status.READY,"Validate dataset before execution");
  try {
   var revision=revisions.capture(run.getDataset().getId(),run.getProject().getId());
   StatisticalAnalysisService.require(jdbc.queryForObject("SELECT status FROM research_datasets WHERE id=?",String.class,run.getDataset().getId()).equals("READY"),"Validate dataset before execution");
   var parameters=mapper.readValue(run.getParametersJson(),StatisticalAnalysisService.Parameters.class);
   // No reads from mutable dataset values occur after this point.
   var payload=statistics.calculate(run.getAnalysisType(),revision.snapshot(),parameters);
   run.setDatasetRevisionId(revision.id());run.setStatus(AnalysisRun.Status.COMPLETED);run.setCompletedAt(OffsetDateTime.now());runs.saveAndFlush(run);
   var result=new AnalysisResult();result.setAnalysisRun(run);result.setProject(run.getProject());result.setCreatedBy(user);result.setGeneratedBy(ContentOrigin.DETERMINISTIC_SYSTEM);result.setResultOrigin(AnalysisResult.ResultOrigin.SYSTEM_CALCULATED);result.setDatasetRevisionId(revision.id());result.setParametersSnapshot(run.getParametersJson());result.setSummary(run.getAnalysisType()+" — deterministic server calculation");result.setResultPayloadJson(mapper.writeValueAsString(payload));result.setDatasetRecordCount((long)revision.snapshot().path("records").size());result.setDatasetVariableCount(revision.snapshot().path("variables").size());result.setDatasetObservedUpdatedAt(run.getDataset().getUpdatedAt());return AnalysisResultResponse.from(results.saveAndFlush(result));
  }catch(com.fasterxml.jackson.core.JsonProcessingException e){throw new IllegalArgumentException("Invalid analysis parameters",e);}
 }
 @Transactional
 public Map<String,Object> provenance(UUID id,User user){var run=authorized(id,user,false);if(run.getDatasetRevisionId()==null)return Map.of("legacy",true,"message","Legacy result — immutable dataset revision was not captured.");var analysis=revisions.load(run.getDatasetRevisionId(),run.getDataset().getId(),run.getProject().getId());var current=revisions.capture(run.getDataset().getId(),run.getProject().getId());boolean stale=!analysis.hash().equals(current.hash());return Map.of("datasetRevisionId",analysis.id(),"analysisRevision",analysis.number(),"currentDatasetRevision",current.number(),"stale",stale,"message",stale?"Dataset changed after this analysis. Re-run analysis.":"Dataset unchanged.");}
 @Transactional(readOnly=true)
 public StatisticalRecommendationService.Advice recommend(UUID projectId,UUID datasetId,User user,StatisticalRecommendationService.Intent intent,List<UUID> ids,boolean paired){
  authorization.requireProjectViewer(projectId,user);
  var ds=jdbc.queryForList("SELECT id FROM research_datasets WHERE id=? AND project_id=?",datasetId,projectId);StatisticalAnalysisService.require(!ds.isEmpty(),"Dataset/project mismatch");
  List<com.researchassistant.dataset.model.DatasetVariable.MeasurementLevel> levels=new ArrayList<>();for(UUID id:ids){var found=jdbc.queryForList("SELECT type,measurement_level FROM dataset_variables WHERE id=? AND dataset_id=?",id,datasetId);StatisticalAnalysisService.require(found.size()==1,"Variable does not belong to dataset");String level=found.getFirst().get("measurement_level").toString();
  StatisticalAnalysisService.require(!Set.of("INTERVAL","RATIO").contains(level)||Set.of("INTEGER","DECIMAL").contains(found.getFirst().get("type").toString()),"Continuous analysis requires stored numeric types");levels.add(com.researchassistant.dataset.model.DatasetVariable.MeasurementLevel.valueOf(found.getFirst().get("measurement_level").toString()));}
  Integer groups=null;if(ids.size()==2)groups=jdbc.queryForObject("SELECT COUNT(DISTINCT COALESCE(v.category_code,v.string_value,v.boolean_value::text,v.integer_value::text,v.decimal_value::text)) FROM dataset_values v JOIN dataset_records r ON r.id=v.record_id WHERE r.dataset_id=? AND v.variable_id=? AND NOT v.missing AND COALESCE(v.category_code,v.string_value,v.boolean_value::text,v.integer_value::text,v.decimal_value::text) <> COALESCE((SELECT missing_value_code FROM dataset_variables WHERE id=v.variable_id),'')",Integer.class,datasetId,ids.get(1));
  int n=jdbc.queryForObject("SELECT COUNT(*) FROM dataset_records WHERE dataset_id=?",Integer.class,datasetId);
  return new StatisticalRecommendationService().recommend(new StatisticalRecommendationService.Design(intent,levels,groups,paired,n,null));
 }
}
