export interface ProjectWorkChange { projectId?: string; resourceId?: string }
export function announceProjectWorkChange(url: string | undefined, method: string | undefined, data: unknown) {
  if (url?.endsWith('/copilot/context')) return;
  if (!method || ['get', 'head', 'options'].includes(method.toLowerCase()) || !url) return;
  const projectId = url.match(/\/projects\/([^/?]+)/)?.[1];
  const responseProject = data && typeof data === 'object' && 'projectId' in data && typeof data.projectId === 'string' ? data.projectId : undefined;
  const responseDataset = data && typeof data === 'object' && 'datasetId' in data && typeof data.datasetId === 'string' ? data.datasetId : undefined;
  const resourceId = responseDataset ?? url.match(/\/(?:reports|report-chapters|report-sections|datasets|methodologies|instruments|analysis-runs|findings|conclusions|recommendations)\/([^/?]+)/)?.[1];
  if (projectId || responseProject || resourceId) window.dispatchEvent(new CustomEvent<ProjectWorkChange>('project-work-state-changed', { detail: { projectId: projectId ?? responseProject, resourceId } }));
}
