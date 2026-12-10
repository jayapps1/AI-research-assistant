import { lazy, Suspense } from 'react';
import { AssistantResponse } from '../../components/AssistantResponse';
import type { GeneratedDraftResponse } from '../../types/api';
const RichEditor = lazy(() => import('../../components/editor/ReportRichEditor').then(m => ({ default: m.ReportRichEditor })));
export function GeneratedSectionPreview({ draft, label }: { draft: GeneratedDraftResponse; label: string }) {
  return <div aria-label={draft.draftContentJson ? label : undefined}>
    {draft.draftContentJson ? <Suspense fallback={<p>Loading structured preview…</p>}><RichEditor contentJson={draft.draftContentJson} readOnly /></Suspense> : <AssistantResponse content={draft.draftText} ariaLabel={label} />}
    {draft.artifacts?.map(artifact => <p key={artifact.id} role={artifact.status === 'FAILED' ? 'alert' : 'status'}><strong>{artifact.type}: {artifact.status === 'READY' ? 'Ready' : artifact.code}</strong> — {artifact.instruction}{artifact.message && `: ${artifact.message}`}</p>)}
  </div>;
}
