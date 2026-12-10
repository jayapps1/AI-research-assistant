import type { QueryClient } from '@tanstack/react-query';

/** Both library views and the editor's citation picker must observe the same project state. */
export function invalidateProjectReferenceState(client: QueryClient, projectId: string) {
  for (const name of ['references', 'project-references', 'documents', 'draft-sources', 'gap-sources', 'reports', 'rag-conversations', 'reference-metadata', 'academic-context', 'project-dashboard']) {
    void client.invalidateQueries({ queryKey: [name, projectId] });
  }
  void client.invalidateQueries({ predicate: query => typeof query.queryKey[0] === 'string' && (query.queryKey[0].startsWith('report-') || ['reference-detail', 'citation-preview', 'formatted-citation', 'document-citation'].includes(query.queryKey[0])) });
}
