import type { DatasetSummary, EvidenceSummary, ReportDestination, Requirement, WorkRecord } from '../projectWork/types';
import type { NextAction } from '../intelligence/types';
import type { SectionGenerationCapabilities, RagAnswer } from '../../types/api';
export type CopilotArea = 'OVERVIEW' | 'PROJECT_WORK' | 'ANALYSIS' | 'REPORT' | 'SOURCES' | 'EVIDENCE';
export type CopilotActionType = 'ASK' | 'EXPLAIN_RESULTS' | 'OPEN_SECTION_ASSISTANT' | 'OPEN_EVIDENCE' | 'OPEN_STUDIO' | 'REVIEW_WORK' | 'NEXT_ACTION';
export interface CopilotSelection {
 area: CopilotArea; moduleKey?: string; objectiveId?: string; requirementId?: string; testCaseId?: string; datasetId?: string; analysisRunId?: string;
 findingId?: string; reportId?: string; chapterId?: string; sectionId?: string; evidenceIds?: string[]; documentIds?: string[];
 sourceScope?: 'PROJECT_ALL_DOCUMENTS' | 'SELECTED_DOCUMENTS'; includeSources?: boolean;
}
export interface CopilotAction { type: CopilotActionType; label: string; available: boolean; unavailableReason: string | null; targetRoute: string | null; providerBacked: boolean }
export interface CopilotContext {
 project: { projectId: string; workspaceId: string; title: string; workspaceType: string; projectType: string; templateId: string | null; templateName: string };
 selection: CopilotSelection; contextLabel: string; objective: { id: string; text: string } | null;
 facts: { label: string; value: string; provenance: string }[]; requirements: Requirement[]; workRecords: WorkRecord[];
 testing: { defined: number; executed: number; passed: number; failed: number; notExecuted: number; withEvidence: number };
 datasets: DatasetSummary[]; empiricalResults: { resultId: string; analysisRunId: string; datasetId: string | null; analysisType: string; source: string; parameters: string | null; resultPayloadJson: string | null; summary: string }[];
 evidence: EvidenceSummary[]; reportDestinations: ReportDestination[];
 templateRequirements: { key: string; heading: string; semanticPurpose: string; required: boolean; evidenceExpectations: string[]; analysisExpectations: string[] }[];
 sectionReadiness: { sectionId: string; heading: string; status: string; prerequisites: string[]; targetRoute: string } | null;
 projectReadiness: number | null; reportReadiness: number | null; nextBestActions: NextAction[];
 availableDocuments: { id: string; title: string }[]; generationCapabilities: SectionGenerationCapabilities | null;
 actions: CopilotAction[]; warnings: string[]; sourcesChangedSinceSectionSave: boolean;
}
export interface CopilotAnswer extends RagAnswer { conversationId: string }
