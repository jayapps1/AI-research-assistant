import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { reportApi } from '../../api/endpoints';
import { Button, Card, Modal } from '../../components/ui';
import { invalidateProjectReferenceState } from './referenceClientState';

export interface DuplicateScan {
  groups: { confidence: 'EXACT' | 'HIGH_CONFIDENCE' | 'POSSIBLE'; reason: string; references: {
    id: string; projectReferenceId: string; title: string; doi?: string; year?: number; metadataStatus?: string;
    containerTitle?: string; authors?: { familyName?: string; givenName?: string; literalName?: string }[];
  }[] }[];
}
export function ReferenceDuplicateReview({ projectId }: { projectId: string }) {
  const queryClient = useQueryClient();
  const [review, setReview] = useState<DuplicateScan['groups'][number] | null>(null);
  const [survivor, setSurvivor] = useState('');
  const [confirmed, setConfirmed] = useState(false);
  const scan = useMutation({ mutationFn: () => reportApi.duplicateReferences(projectId) });
  const merge = useMutation({
    mutationFn: () => reportApi.mergeReferences(projectId, { survivorProjectReferenceId: survivor, redundantProjectReferenceIds: review!.references.filter(r => r.projectReferenceId !== survivor).map(r => r.projectReferenceId), confirmed }),
    onSuccess: () => {
      setReview(null); setConfirmed(false);
      invalidateProjectReferenceState(queryClient, projectId);
      scan.mutate();
    },
  });
  const message = (error: unknown) => error instanceof Error ? error.message : 'Request failed. Please retry.';
  return <Card style={{ marginTop: 20 }}>
    <h2>Duplicate References</h2>
    <p className="muted">Checks this project only. Review metadata before choosing the reference to keep. Metadata correction is a separate action.</p>
    <Button type="button" variant="secondary" disabled={scan.isPending || merge.isPending} onClick={() => scan.mutate()}>{scan.isPending ? 'Checking duplicates...' : 'Check Duplicates'}</Button>
    {scan.error && <p role="alert">{message(scan.error)}</p>}
    {scan.data && <div role="status"><p>{scan.data.groups.length ? `${scan.data.groups.length} duplicate group${scan.data.groups.length === 1 ? '' : 's'} found.` : 'No duplicates found.'}</p>
      {scan.data.groups.map((group, index) => <div key={group.references.map(r => r.projectReferenceId).join('-')} style={{ padding: 12, borderTop: '1px solid var(--border)' }}>
        <strong>Group {index + 1}: {group.reason}</strong>
        <p>Match confidence: {group.confidence.replaceAll('_', ' ')}</p>
        {group.references.map(ref => <p key={ref.projectReferenceId}>{ref.title} ({ref.year || 'Year unavailable'})<br />DOI: {ref.doi || 'Not provided'} · Metadata: {ref.metadataStatus || 'Needs review'}</p>)}
        <Button type="button" variant="secondary" onClick={() => { setReview(group); setSurvivor(group.references[0].projectReferenceId); setConfirmed(false); merge.reset(); }}>Review and Merge Group {index + 1}</Button>
      </div>)}
    </div>}
    <Modal open={!!review} title="Review Reference Merge" onClose={() => { if (!merge.isPending) setReview(null); }}>
      <p>Select the metadata record to keep. All citation and evidence bindings will point to it. Uploaded source files remain attached. Restrictions are retained if either reference was excluded from AI or citations.</p>
      {review?.references.map(ref => <label key={ref.projectReferenceId} style={{ display: 'block', marginBottom: 16 }}>
        <input type="radio" name="surviving-reference" value={ref.projectReferenceId} checked={survivor === ref.projectReferenceId} onChange={() => setSurvivor(ref.projectReferenceId)} /> Keep: {ref.title}
        <div>{ref.authors?.map(a => a.literalName || [a.givenName, a.familyName].filter(Boolean).join(' ')).join('; ')} · {ref.year || 'Year unavailable'} · {ref.containerTitle}</div>
        <div>DOI: {ref.doi || 'Not provided'} · Metadata: {ref.metadataStatus || 'Needs review'}</div>
      </label>)}
      <label><input type="checkbox" checked={confirmed} onChange={e => setConfirmed(e.target.checked)} /> I confirm these references describe the same work. This merge cannot be undone.</label>
      {merge.error && <p role="alert">{message(merge.error)}</p>}
      <div className="toolbar" style={{ marginTop: 16 }}><Button type="button" variant="secondary" disabled={merge.isPending} onClick={() => setReview(null)}>Cancel</Button><Button type="button" disabled={!confirmed || !survivor || merge.isPending} onClick={() => merge.mutate()}>{merge.isPending ? 'Merging...' : 'Confirm Merge'}</Button></div>
    </Modal>
  </Card>;
}
