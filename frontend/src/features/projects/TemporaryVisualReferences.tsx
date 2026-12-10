import { useEffect, useRef, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { projectEvidenceApi } from '../../api/endpoints';
import { visualReferenceApi, type TemporaryVisualReference } from '../../api/visualReferences';
import { Button } from '../../components/ui';

export interface SelectedVisualReference extends TemporaryVisualReference { enabled: boolean }
const safeTypes = ['image/png', 'image/jpeg', 'image/jpg', 'image/webp', 'image/gif', 'image/svg+xml'];
function validateReferenceFile(file: File): string | undefined {
  if (!safeTypes.includes(file.type)) return 'Choose a PNG, JPEG, WEBP, GIF or SVG image.';
  if (!file.size || file.size > 25 * 1024 * 1024) return 'Choose a nonempty image no larger than 25 MB.';
}
function ReferenceThumbnail({ reference }: { reference: TemporaryVisualReference }) {
  const [src, setSrc] = useState('');
  useEffect(() => {
    let active = true; let url = '';
    visualReferenceApi.content(reference.contentUrl).then(blob => {
      if (active) { url = URL.createObjectURL(blob); setSrc(url); }
    }).catch(() => {});
    return () => { active = false; if (url) URL.revokeObjectURL(url); };
  }, [reference.contentUrl]);
  return src ? <a href={src} target="_blank" rel="noreferrer" aria-label={`Preview ${reference.originalFilename}`}><img src={src} alt={reference.originalFilename} style={{ width: 64, height: 48, objectFit: 'contain' }} /></a> : <span>Image</span>;
}
export function TemporaryVisualReferences({ projectId, sectionId, value, onChange, disabled, onBusy }: {
  projectId: string; sectionId: string; value: SelectedVisualReference[]; onChange: (refs: SelectedVisualReference[]) => void; disabled?: boolean; onBusy: (busy: boolean) => void;
}) {
  const input = useRef<HTMLInputElement>(null);
  const [mode, setMode] = useState<'url' | 'library' | null>(null);
  const [url, setUrl] = useState(''); const [search, setSearch] = useState('');
  const [error, setError] = useState(''); const [status, setStatus] = useState('');
  const library = useQuery({ queryKey: ['visual-reference-library', projectId], queryFn: () => projectEvidenceApi.list(projectId), enabled: mode === 'library' });
  const run = async (label: string, operation: () => Promise<void>) => {
    setError(''); setStatus(label); onBusy(true);
    try { await operation(); } catch (cause) {
      const e = cause as { response?: { data?: { message?: string } }; message?: string };
      setError(e.response?.data?.message || e.message || 'Unable to process this image. Your selections are preserved.');
    } finally { setStatus(''); onBusy(false); }
  };
  const add = (reference: TemporaryVisualReference) => onChange([...value, { ...reference, enabled: true }]);
  const busy = disabled || Boolean(status);
  return <section aria-label="Visual references" style={{ minWidth: 0 }}>
    <strong>Visual references <span className="muted">(current generation only)</span></strong>
    <p className="muted">Drafting context only. Images are not inserted into the report. Temporary references expire after 24 hours. Image analysis uses AI credits; completed analysis is reused.</p>
    <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
      <input ref={input} type="file" accept={safeTypes.join(',')} aria-label="Upload visual reference" hidden onChange={e => {
        const file = e.target.files?.[0]; e.target.value = ''; if (!file) return;
        const invalid = validateReferenceFile(file); if (invalid) { setError(invalid); return; }
        void run('Uploading...', async () => add(await visualReferenceApi.upload(projectId, sectionId, file)));
      }} />
      <Button type="button" variant="secondary" disabled={busy || value.length >= 8} onClick={() => input.current?.click()}>Upload image</Button>
      <Button type="button" variant="secondary" disabled={busy || value.length >= 8} aria-expanded={mode === 'url'} onClick={() => setMode(mode === 'url' ? null : 'url')}>Image URL</Button>
      <Button type="button" variant="secondary" disabled={busy || value.length >= 8} aria-expanded={mode === 'library'} onClick={() => setMode(mode === 'library' ? null : 'library')}>Existing project image</Button>
    </div>
    {mode === 'url' && <div>
      <label>Public HTTPS image URL<input type="url" value={url} onChange={e => setUrl(e.target.value)} style={{ width: '100%' }} disabled={busy} /></label>
      <Button type="button" disabled={busy} onClick={() => {
        try { const parsed = new URL(url); if (parsed.protocol !== 'https:' || parsed.username || parsed.password) throw new Error(); }
        catch { setError('Enter a public HTTPS image URL without embedded credentials.'); return; }
        void run('Downloading...', async () => { add(await visualReferenceApi.importUrl(projectId, sectionId, url)); setMode(null); });
      }}>Add URL</Button>
    </div>}
    {mode === 'library' && <div>
      <label>Search project images<input value={search} onChange={e => setSearch(e.target.value)} /></label>
      {library.isPending && <p role="status">Loading project images...</p>}
      {library.isError && <p role="alert">Unable to load project images.</p>}
      <div style={{ maxHeight: 180, overflowY: 'auto' }}>{library.data?.filter(e => e.mimeType.startsWith('image/') && (e.caption + ' ' + e.originalFilename + ' ' + e.evidenceType).toLowerCase().includes(search.toLowerCase())).map(e => <Button key={e.id} type="button" variant="secondary" disabled={busy} onClick={() => void run('Selecting...', async () => { add(await visualReferenceApi.select(projectId, sectionId, e.id)); setMode(null); })}>{e.caption || e.originalFilename} {e.aiAnalysisStatus === 'COMPLETED' ? '(Analysed)' : ''}</Button>)}</div>
    </div>}
    {status && <p role="status">{status}</p>}
    {error && <p role="alert">{error}</p>}
    <div style={{ display: 'grid', gap: 8, marginTop: 8 }}>
      {value.map(reference => <div key={reference.id} style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: 10, border: '1px solid var(--border, #475569)', padding: 8, borderRadius: 8 }}>
        <ReferenceThumbnail reference={reference} />
        <div style={{ minWidth: 0, flex: 1, overflowWrap: 'anywhere' }}><strong>{reference.originalFilename}</strong><div>Analysis: {reference.analysisStatus === 'COMPLETED' ? '? Analysed' : reference.analysisStatus.replaceAll('_', ' ')}</div>
          <label><input type="checkbox" checked={reference.enabled} disabled={busy} onChange={e => onChange(value.map(r => r.id === reference.id ? { ...r, enabled: e.target.checked } : r))} />Use in generation</label>
          {reference.analysisJson && <details><summary>Analysis details</summary><p style={{ maxHeight: 140, overflowY: 'auto', whiteSpace: 'pre-wrap' }}>{reference.analysisJson}</p></details>}
        </div>
        {reference.analysisStatus !== 'COMPLETED' && <Button type="button" variant="secondary" disabled={busy} onClick={() => void run('Analyzing...', async () => {
          const result = await visualReferenceApi.analyze(projectId, reference.id); onChange(value.map(r => r.id === reference.id ? { ...result, enabled: r.enabled } : r));
        })}>Analyze image</Button>}
        <Button type="button" variant="secondary" disabled={busy} aria-label={`Remove ${reference.originalFilename}`} onClick={() => void run('Removing...', async () => {
          await visualReferenceApi.remove(projectId, reference.id); onChange(value.filter(r => r.id !== reference.id));
        })}>Remove</Button>
      </div>)}
    </div>
  </section>;
}
