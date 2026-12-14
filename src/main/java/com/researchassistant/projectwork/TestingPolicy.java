package com.researchassistant.projectwork;

import java.util.List;
import static com.researchassistant.projectwork.ProjectWorkDtos.*;

/** Execution, supporting evidence and outcome health are separate observations. */
public final class TestingPolicy {
    private TestingPolicy() {}
    public record Metrics(int defined, int executed, int passed, int failed, int blocked,
                          int notExecuted, int withEvidence, int withoutEvidence) {}

    public static boolean executed(WorkRecord test) {
        return test.kind() == RecordKind.TEST_CASE
            && List.of(WorkStatus.PASSED, WorkStatus.FAILED, WorkStatus.BLOCKED).contains(test.status())
            && test.actualResult() != null && !test.actualResult().isBlank();
    }

    public static boolean evidence(WorkRecord test, List<EvidenceSummary> evidence) {
        return evidence.stream().anyMatch(e -> e.available() && e.empirical() && test.evidenceIds().contains(e.id()));
    }

    public static Metrics metrics(List<WorkRecord> records, List<EvidenceSummary> evidence) {
        var tests = records.stream().filter(t -> t.kind() == RecordKind.TEST_CASE && t.required()).toList();
        int executed = (int) tests.stream().filter(TestingPolicy::executed).count();
        int supported = (int) tests.stream().filter(t -> evidence(t, evidence)).count();
        return new Metrics(tests.size(), executed,
            count(tests, WorkStatus.PASSED), count(tests, WorkStatus.FAILED), count(tests, WorkStatus.BLOCKED),
            tests.size() - executed, supported, tests.size() - supported);
    }

    private static int count(List<WorkRecord> tests, WorkStatus status) {
        return (int) tests.stream().filter(TestingPolicy::executed).filter(t -> t.status() == status).count();
    }
}
