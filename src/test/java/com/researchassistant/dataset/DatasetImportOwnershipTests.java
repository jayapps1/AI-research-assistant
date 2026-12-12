package com.researchassistant.dataset;
import com.researchassistant.dataset.service.DatasetImportService;
import com.researchassistant.dataset.repository.*;
import com.researchassistant.dataset.model.*;
import com.researchassistant.project.service.*;
import com.researchassistant.project.entity.ResearchProject;
import com.researchassistant.identity.entity.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;
class DatasetImportOwnershipTests {
 @TempDir Path directory;
 @Test void importJobRecordsTheAuthenticatedUploaderAndRetainsProjectOwnership() {
  var datasets=mock(ResearchDatasetRepository.class);var jobs=mock(DatasetImportJobRepository.class);var auth=mock(ProjectAuthorizationService.class);
  var project=new ResearchProject();project.setId(UUID.randomUUID());var user=new User();user.setId(UUID.randomUUID());
  var context=mock(ProjectAuthorizationContext.class);when(context.project()).thenReturn(project);when(auth.requireProjectEditor(project.getId(),user)).thenReturn(context);
  when(datasets.save(any())).thenAnswer(inv->{ResearchDataset d=inv.getArgument(0);d.setId(UUID.randomUUID());return d;});
  when(jobs.save(any())).thenAnswer(inv->{DatasetImportJob j=inv.getArgument(0);j.setId(UUID.randomUUID());return j;});
  var service=new DatasetImportService(datasets,jobs,mock(DatasetImportColumnMappingRepository.class),mock(DatasetVariableRepository.class),mock(DatasetRecordRepository.class),mock(DatasetValueRepository.class),auth,directory.toString());
  var response=service.start(project.getId(),user,new MockMultipartFile("file","acceptance.csv","text/csv","step,note\nrequest,acceptance fixture\n".getBytes(StandardCharsets.UTF_8)));
  verify(jobs).save(argThat(job->job.getUploadedBy()==user&&job.getDataset().getProject()==project&&job.getStatus()==DatasetImportJob.Status.AWAITING_MAPPING));
  assertThat(response.datasetId()).isNotNull();assertThat(response.importJobId()).isNotNull();
 }
}
