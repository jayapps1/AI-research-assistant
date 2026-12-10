import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { reportApi } from '../../api/endpoints';
import { Button } from '../../components/ui';

/** Use the same canonical renderer as citations, bibliography and exports. */
export function CanonicalReferencePreview({ projectId, referenceId, style, number, ready }: { projectId: string; referenceId: string; style: string; number: number; ready: boolean }) {
  const [copied, setCopied] = useState(false);
  const query = useQuery({ queryKey: ['references', projectId, 'formatted', referenceId, style, number], enabled: ready,
    queryFn: () => reportApi.formatCitation({ referenceId, style, context: 'REFERENCE_LIST', citationNumber: number }) });
  const text = query.data?.metadataComplete && typeof query.data.text === 'string' ? query.data.text : '';
  if (!ready) return <p className="muted">Citation metadata needs review. The research source is retained.</p>;
  if (query.error) return <p role="alert">Citation preview could not be loaded. Review the metadata or retry.</p>;
  return <div><p>{query.isPending ? 'Loading citation preview…' : text || 'Citation metadata needs review.'}</p>
    <Button type="button" variant="secondary" disabled={!text} onClick={async () => { try { await navigator.clipboard.writeText(text); setCopied(true); } catch { setCopied(false); } }}>{copied ? 'Copied!' : 'Copy'}</Button>
  </div>;
}
