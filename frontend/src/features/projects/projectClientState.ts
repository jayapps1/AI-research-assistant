import type { QueryClient } from '@tanstack/react-query';

export function clearProjectClientState(client: QueryClient, projectId: string) {
  const belongsToProject = (query: { queryKey: readonly unknown[] }) => query.queryKey.some(part => part === projectId)
    || (typeof query.queryKey[0] === 'string' && query.queryKey[0].startsWith('report-'));
  void client.cancelQueries({ predicate: belongsToProject });
  client.removeQueries({ predicate: belongsToProject });
  client.setQueriesData<{ content: { id: string }[] }>({ queryKey: ['projects'] }, previous =>
    previous?.content ? { ...previous, content: previous.content.filter(project => project.id !== projectId) } : previous);

  for (let index = localStorage.length - 1; index >= 0; index--) {
    const key = localStorage.key(index);
    if (key?.startsWith('activeProject:') && localStorage.getItem(key) === projectId) localStorage.removeItem(key);
  }
  window.dispatchEvent(new CustomEvent('skilite:project-unavailable', { detail: projectId }));
}
