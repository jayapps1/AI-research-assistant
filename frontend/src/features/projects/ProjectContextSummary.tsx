import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { projectApi } from '../../api/endpoints';

export function ProjectContextSummary({ projectId }: { projectId: string }) {
  const [open, setOpen] = useState(false);
  const query = useQuery({ queryKey: ['academic-context', projectId], queryFn: () => projectApi.academicContext(projectId), enabled: open && !!projectId });
  return <details open={open} onToggle={e => setOpen(e.currentTarget.open)}>
    <summary>Saved Project Context Summary</summary>
    <p className="muted">Derived from saved project information. Temporary generation instructions are separate; metadata changes affect future generation.</p>
    {query.isFetching && <p>Loading project context…</p>}
    {query.error && <p role="alert">The saved context could not be loaded.</p>}
    {query.data && <pre style={{ whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }}>{query.data.summary}</pre>}
  </details>;
}
