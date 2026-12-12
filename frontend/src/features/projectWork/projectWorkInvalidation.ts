import type { QueryClient } from '@tanstack/react-query';
import type { ProjectIntelligence } from './types';
import type { ProjectWorkChange } from './projectWorkEvents';
const registrations = new WeakMap<QueryClient, { references: number; listener: (event: Event) => void }>();
/** App-level registration survives navigation away from Project Work; inactive summaries are marked stale too. */
export function registerProjectWorkInvalidation(client: QueryClient) {
  const existing = registrations.get(client);
  if (existing) existing.references++;
  else {
    const listener = (event: Event) => {
      const change = (event as CustomEvent<ProjectWorkChange>).detail;
      if (change.projectId) for (const prefix of ['project-readiness', 'analysis-intelligence', 'project-traceability', 'copilot-context']) void client.invalidateQueries({ queryKey: [prefix, change.projectId] });
      for (const [key, data] of client.getQueriesData<ProjectIntelligence>({ queryKey: ['project-intelligence'] })) {
        const projectId = key[1];
        if (typeof projectId !== 'string') continue;
        const resource = change.resourceId;
        const owned = !!resource && !!data && (data.reportId === resource || data.datasets.some(d => d.id === resource) || data.reportCoverage.some(c => c.chapterId === resource) || data.reportSections.some(s => s.sectionId === resource));
        const methods = client.getQueryData<{ id: string }[]>(['methodologies', projectId]);
        const methodOwned = !!resource && Array.isArray(methods) && methods.some(m => m.id === resource);
        if (change.projectId === projectId || owned || methodOwned) {
          void client.invalidateQueries({ queryKey: key, exact: true });
          for (const prefix of ['project-readiness', 'analysis-intelligence', 'project-traceability', 'copilot-context']) void client.invalidateQueries({ queryKey: [prefix, projectId] });
        }
      }
    };
    registrations.set(client, { references: 1, listener });
    window.addEventListener('project-work-state-changed', listener);
  }
  return () => { const registration = registrations.get(client); if (!registration) return; if (--registration.references === 0) { window.removeEventListener('project-work-state-changed', registration.listener); registrations.delete(client); } };
}
