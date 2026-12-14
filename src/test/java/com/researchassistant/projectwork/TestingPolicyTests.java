package com.researchassistant.projectwork;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static com.researchassistant.projectwork.ProjectWorkDtos.*;

class TestingPolicyTests {
    private final UUID evidenceId=UUID.randomUUID();
    WorkRecord test(WorkStatus status,String actual) {
        return new WorkRecord(UUID.randomUUID(),UUID.randomUUID(),"TC",RecordKind.TEST_CASE,
            "Fixture",null,status,true,null,null,TestType.SYSTEM,"Expected success",actual,null,null,null,List.of(evidenceId),0,null,null);
    }
    @Test void eightPassesAndTwoFailuresAreTenExecutedTests() {
        var records=new ArrayList<WorkRecord>();
        for(int n=0;n<10;n++)records.add(test(n<8?WorkStatus.PASSED:WorkStatus.FAILED,"Observed fixture outcome"));
        var metrics=TestingPolicy.metrics(records,List.of(new EvidenceSummary(evidenceId,"TEST_RESULT","Observed",null,null,true,true)));
        assertThat(metrics.defined()).isEqualTo(10);assertThat(metrics.executed()).isEqualTo(10);
        assertThat(metrics.passed()).isEqualTo(8);assertThat(metrics.failed()).isEqualTo(2);
        assertThat(metrics.notExecuted()).isZero();assertThat(metrics.withEvidence()).isEqualTo(10);
    }
    @Test void expectedResultsAndPlannedStatusesAreNotExecution() {
        assertThat(TestingPolicy.executed(test(WorkStatus.FAILED,""))).isFalse();
        assertThat(TestingPolicy.executed(test(WorkStatus.NOT_EXECUTED,"An actual note"))).isFalse();
        assertThat(TestingPolicy.executed(test(WorkStatus.PLANNED,"An actual note"))).isFalse();
        assertThat(TestingPolicy.executed(test(WorkStatus.BLOCKED,"Observed blocking condition"))).isTrue();
    }
    @Test void illustrativeOrUnavailableEvidenceDoesNotSatisfySupport() {
        var test=test(WorkStatus.FAILED,"Observed failure");
        assertThat(TestingPolicy.evidence(test,List.of(new EvidenceSummary(evidenceId,"TEST_RESULT",null,null,null,false,true)))).isFalse();
        assertThat(TestingPolicy.metrics(List.of(test),List.of()).withoutEvidence()).isEqualTo(1);
    }
}
