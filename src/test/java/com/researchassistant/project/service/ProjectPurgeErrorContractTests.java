package com.researchassistant.project.service;

import com.researchassistant.common.error.CodedApiException;
import com.researchassistant.common.error.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;

class ProjectPurgeErrorContractTests {
    @Test void externalOwnershipIsExposedAsAStableCodeWithStructuredDependencyDetails() {
        var request=new MockHttpServletRequest("DELETE","/api/v1/projects/disposable/permanent");
        var failure=new CodedApiException(HttpStatus.CONFLICT,CodedApiException.PROJECT_PURGE_EXTERNAL_REFERENCE,
                "Resolve the surviving dependency.",Map.of("table","external_resource","ownership","EXTERNAL"),null);
        var response=new GlobalExceptionHandler().handleCodedFailure(failure,request);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().errorCode()).isEqualTo("PROJECT_PURGE_EXTERNAL_REFERENCE");
        assertThat(response.getBody().validationErrors()).containsEntry("table","external_resource");
    }
}
