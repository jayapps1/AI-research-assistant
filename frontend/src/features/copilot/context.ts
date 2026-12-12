import type { CopilotSelection } from './types';
export function selectionFromRoute(pathname: string, search: string): CopilotSelection {
 const params = new URLSearchParams(search);
 const page = pathname.split('/')[4];
 const area = page === 'analysis' ? 'ANALYSIS' : ['report', 'reports'].includes(page) ? 'REPORT' : ['research', 'writing'].includes(page) ? 'PROJECT_WORK' : ['sources', 'documents'].includes(page) ? 'SOURCES' : page === 'evidence' ? 'EVIDENCE' : 'OVERVIEW';
 const selection: CopilotSelection = { area };
 for (const key of ['objectiveId', 'requirementId', 'testCaseId', 'datasetId', 'analysisRunId', 'findingId', 'reportId', 'chapterId', 'sectionId'] as const) {
  const value = params.get(key); if (value) selection[key] = value;
 }
 if (params.get('module')) selection.moduleKey = params.get('module')!;
 return selection;
}
export function openProjectCopilot(projectId: string, selection: CopilotSelection) {
 window.dispatchEvent(new CustomEvent('project-copilot-context', { detail: { projectId, selection, open: true } }));
}
export function publishCopilotContext(projectId: string, selection: CopilotSelection) {
 window.dispatchEvent(new CustomEvent('project-copilot-context', { detail: { projectId, selection, open: false } }));
}
