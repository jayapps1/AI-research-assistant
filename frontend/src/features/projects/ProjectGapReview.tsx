import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api } from '../../api/client';
import { documentApi } from '../../api/endpoints';
import { AssistantResponse } from '../../components/AssistantResponse';
import { Button, Select } from '../../components/ui';
import { pageContent } from '../../utils/collections';

export interface ProjectGap {
  projectId: string; text: string; status: 'PROVISIONAL' | 'ACCEPTED' | 'REJECTED';
  confidence: string; reason: string; queryId?: string; revision: number;
}

export function ProjectGapReview({ projectId, reportId }: { projectId: string; reportId: string }) {
  const client = useQueryClient();
  const url = `/projects/${projectId}/research-gap`;
  const [open, setOpen] = useState(false);
  const [edit, setEdit] = useState<string | null>(null);
  const [scope, setScope] = useState('ALL_PROJECT_DOCUMENTS');
  const [selected, setSelected] = useState<string[]>([]);
  const gap = useQuery({ queryKey: ['research-gap', projectId], queryFn: () => api.get<ProjectGap | null>(url).then(r => r.data), enabled: open });
  const documents = useQuery({ queryKey: ['gap-sources', projectId], queryFn: () => documentApi.list(projectId, 0, 100, { status: 'READY' }), enabled: open && scope === 'SELECTED_DOCUMENTS' });
  const refresh = () => {
    setEdit(null);
    client.invalidateQueries({ queryKey: ['research-gap', projectId] });
    client.invalidateQueries({ queryKey: ['project', projectId] });
  };
  const generate = useMutation({ mutationFn: () => api.post<ProjectGap>(url, { reportId, sourceScope: scope, documentIds: scope === 'SELECTED_DOCUMENTS' ? selected : undefined }).then(r => r.data), onSuccess: refresh });
  const review = useMutation({ mutationFn: (action: 'ACCEPT' | 'REJECT') => api.patch<ProjectGap>(url, { action, text: edit ?? gap.data?.text, expectedRevision: gap.data?.revision }).then(r => r.data), onSuccess: refresh });
  const error = gap.error || generate.error || review.error;
  const busy = generate.isPending || review.isPending;
  return <section className="card" aria-label="Research gap review" style={{ marginBottom: 16, padding: 16 }}>
    <Button type="button" variant="secondary" onClick={() => setOpen(value => !value)} disabled={busy}>{open ? 'Hide Gap Review' : 'Review / Discover Research Gap'}</Button>
    {open && <div style={{ display: 'grid', gap: 12, marginTop: 12 }}>
      <p>Discover a provisional gap from reviewed literature and project context. An accepted gap remains authoritative until you edit or reject it. Discovery uses normal generation credits; review and editing do not.</p>
      {error && <p role="alert">{(error as Error).message}{(error as Error & { requestId?: string }).requestId && ` (Request ${(error as Error & { requestId?: string }).requestId})`}</p>}
      {gap.isPending && <p role="status">Loading gap...</p>}
      {gap.data && <>
        <p><strong>{gap.data.status} · {gap.data.confidence} confidence</strong></p><p>{gap.data.reason}</p>
        <AssistantResponse content={gap.data.text} ariaLabel="Proposed research gap" />
        {gap.data.revision > 0 ? <>
          <label>Edit gap before accepting (optional)<textarea className="textarea" value={edit ?? gap.data.text} onChange={e => setEdit(e.target.value)} rows={5} style={{ width: '100%', minHeight: 112 }} /></label>
          <div><Button type="button" disabled={busy || !(edit ?? gap.data.text).trim()} onClick={() => review.mutate('ACCEPT')}>Accept Gap</Button>{' '}
            <Button type="button" variant="secondary" disabled={busy} onClick={() => review.mutate('REJECT')}>Reject Gap</Button></div>
        </> : <p>This gap was approved in a report section. Use the section editor to review or change it.</p>}
      </>}
      {gap.data?.status !== 'ACCEPTED' && !gap.isPending && <>
        <label>Gap evidence scope <Select aria-label="Gap evidence scope" value={scope} onChange={e => setScope(e.target.value)} disabled={busy}>
          <option value="ALL_PROJECT_DOCUMENTS">All Indexed Project Sources</option><option value="SELECTED_DOCUMENTS">Selected Sources</option>
        </Select></label>
        {scope === 'SELECTED_DOCUMENTS' && <div>{pageContent(documents.data).map(doc => <label key={doc.id} style={{ display: 'block' }}>
          <input type="checkbox" checked={selected.includes(doc.id)} disabled={busy} onChange={e => setSelected(ids => e.target.checked ? [...ids, doc.id] : ids.filter(id => id !== doc.id))} /> {doc.title || doc.filename}
        </label>)}</div>}
        <p>Claims are limited to the reviewed sources. Add verified comparable-system documentation before claiming a technology lacks a feature. Review incomplete citation metadata in References.</p>
        <Button type="button" disabled={busy || gap.isError || (scope === 'SELECTED_DOCUMENTS' && selected.length === 0)} onClick={() => generate.mutate()}>{generate.isPending ? 'Discovering gap...' : gap.data ? 'Regenerate Gap from Current Sources' : 'Discover Provisional Gap'}</Button>
      </>}
    </div>}
  </section>;
}
