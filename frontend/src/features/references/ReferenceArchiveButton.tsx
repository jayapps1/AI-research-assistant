import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { reportApi } from '../../api/endpoints';
import { Button, Modal } from '../../components/ui';
import { invalidateProjectReferenceState } from './referenceClientState';

export function ReferenceArchiveButton({ projectId, projectReferenceId, title }: { projectId: string; projectReferenceId: string; title: string }) {
  const [open, setOpen] = useState(false);
  const client = useQueryClient();
  const usage = useMutation({ mutationFn: () => reportApi.referenceUsage(projectReferenceId) });
  const archive = useMutation({ mutationFn: () => reportApi.archiveReference(projectReferenceId), onSuccess: () => {
    setOpen(false); invalidateProjectReferenceState(client, projectId);
  } });
  const error = usage.error || archive.error;
  return <><Button type="button" variant="secondary" onClick={() => { setOpen(true); usage.mutate(); archive.reset(); }}>Remove</Button>
    <Modal open={open} title="Remove Project Reference" onClose={() => { if (!archive.isPending) setOpen(false); }}>
      <p>{title}</p>
      {usage.isPending && <p>Checking citation and evidence bindings...</p>}
      {usage.data && <p>{usage.data.bindingCount} citation/evidence bindings. {usage.data.bindingCount > 0 ? 'This reference is in use. Remove its bindings before removing it from the library.' : 'Remove this unused reference from the active project library? Its record will be archived.'}</p>}
      {error && <p role="alert">{error instanceof Error ? error.message : 'Unable to remove reference.'}</p>}
      <div className="toolbar"><Button type="button" variant="secondary" disabled={archive.isPending} onClick={() => setOpen(false)}>Cancel</Button><Button type="button" variant="danger" disabled={!usage.data || usage.data.bindingCount > 0 || usage.isPending || archive.isPending} onClick={() => archive.mutate()}>{archive.isPending ? 'Removing...' : 'Confirm Removal'}</Button></div>
    </Modal></>;
}
