import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { reportApi } from '../../api/endpoints';
import { Button, Input, Select, Textarea } from '../../components/ui';
import { invalidateProjectReferenceState } from './referenceClientState';

export interface MetadataPreview {
  proposalId: string;
  identityRelationship?: string;
  doiStatus?: string;
  changes: { field: string; current: unknown; proposed: unknown; currentSource: string; proposedSource: string; protectedValue: boolean; changed: boolean }[];
  assessment: { status: string; citationReady: boolean; issues: { message: string }[] };
  identifierConflict: boolean;
  duplicateProjectReferenceIds: string[];
}
const sources = [['LOOKUP','Look Up Bibliographic Metadata'],['DOI', 'Add / Replace DOI'], ['REMOVE_DOI', 'Remove DOI'], ['RIS', 'Import RIS'], ['BIBTEX', 'Import BibTeX'], ['ENDNOTE_XML', 'Import EndNote'], ['SOURCE_URL', 'Add Publisher / Repository URL'], ['PDF_RESCAN', 'Re-scan PDF']] as const;
function display(value: unknown): string {
  if (value == null || value === '') return 'Not provided';
  if (Array.isArray(value)) return value.map(a => a.literalName || [a.givenName, a.middleName, a.familyName].filter(Boolean).join(' ')).join('; ');
  return String(value);
}
export function ReferenceMetadataReview({ projectId, referenceId, onApplied }: { projectId: string; referenceId: string; onApplied: () => void }) {
  const client = useQueryClient();
  const history = useQuery({ queryKey: ['reference-metadata', projectId, referenceId], queryFn: () => reportApi.referenceMetadataHistory(referenceId) });
  const [source, setSource] = useState('DOI');
  const [value, setValue] = useState('');
  const [preview, setPreview] = useState<MetadataPreview | null>(null);
  const [selected, setSelected] = useState<string[]>([]);
  const [replace, setReplace] = useState(false);
  const [confirmDoi, setConfirmDoi] = useState(false);
  const [fileError, setFileError] = useState('');
  const proposal = useMutation({
    mutationFn: () => reportApi.previewReferenceMetadata(referenceId, { source, ...(source === 'DOI' ? { doi: value } : source === 'SOURCE_URL' ? { url: value } : { content: value }) }),
    onSuccess: data => { setPreview(data); setSelected(data.changes.filter(c => !c.protectedValue).map(c => c.field)); setReplace(false); setConfirmDoi(false); },
  });
  const apply = useMutation({
    mutationFn: (fields: string[]) => reportApi.applyReferenceMetadata(referenceId, { proposalId: preview!.proposalId, fields, replaceStrongerMetadata: replace, confirmIdentifierChange: confirmDoi }),
    onSuccess: () => { invalidateProjectReferenceState(client, projectId); setPreview(null); onApplied(); },
  });
  const identityBlocked = preview && ['AMBIGUOUS', 'DIFFERENT_PUBLICATION'].includes(preview.identityRelationship || '') && preview.changes.some(change => ['type', 'title', 'authors', 'year', 'doi'].includes(change.field));
  const pending = proposal.isPending || apply.isPending;
  const error = proposal.error || apply.error;
  const choose = (next: string) => { setSource(next); setValue(''); setPreview(null); setFileError(''); proposal.reset(); apply.reset(); };
  return <section aria-label="Citation Metadata Sources" className="metadata-review">
    <h3>Citation Metadata Sources</h3>
    <p>If the PDF metadata is incomplete, you can add a DOI, RIS, BibTeX or EndNote record later to improve citation accuracy. Your research source stays available.</p>
    <div className="toolbar">{sources.map(([key, label]) => <Button type="button" variant="secondary" key={key} disabled={pending} aria-pressed={source === key || key === 'ENDNOTE_XML' && source === 'ENDNOTE_TAGGED'} onClick={() => choose(key)}>{label}</Button>)}</div>
    {source === 'ENDNOTE_XML' || source === 'ENDNOTE_TAGGED' ? <label>EndNote format<Select value={source} onChange={e => choose(e.target.value)}><option value="ENDNOTE_XML">EndNote XML</option><option value="ENDNOTE_TAGGED">EndNote tagged text</option></Select></label> : null}
    {source === 'DOI' || source === 'SOURCE_URL' ? <label>{source === 'DOI' ? 'DOI or DOI URL' : 'Publisher / Authoritative Repository URL'}<Input value={value} onChange={e => { setValue(e.target.value); setPreview(null); }} placeholder={source === 'DOI' ? '10.xxxx/xxxxx or https://doi.org/...' : 'https://...'} /></label> : !['PDF_RESCAN','LOOKUP','REMOVE_DOI'].includes(source) ? <>
      <label>Upload citation metadata<input type="file" accept=".ris,.bib,.xml,.enw,.txt" disabled={pending} onChange={async e => { const file = e.target.files?.[0]; if (!file) return; if (file.size > 1000000) { setFileError('Choose a metadata file smaller than 1 MB.'); return; } setFileError(''); try { setValue(await file.text()); setPreview(null); } catch { setFileError('The file could not be read. Paste the record instead.'); } }} /></label>
      <label>Citation record<Textarea value={value} maxLength={1000000} rows={5} onChange={e => { setValue(e.target.value); setPreview(null); }} placeholder="Paste one citation record for this paper" /></label>
    </> : source === 'PDF_RESCAN' ? <p>Re-extracts bibliographic candidates from the existing PDF. Research content and embeddings stay unchanged.</p> : source === 'REMOVE_DOI' ? <p>Explicitly remove the canonical DOI and remember it as a rejected candidate. PDF re-scans will not restore it.</p> : null}
    {source === 'SOURCE_URL' && <p className="muted">The source URL is stored for review. It does not automatically verify the other bibliographic fields.</p>}
    {source==='LOOKUP'&&<p className="muted">Search configured scholarly providers using the current DOI or title, authors and year. Ambiguous candidates stay unapproved.</p>}
    <Button type="button" variant="secondary" disabled={pending || !['PDF_RESCAN','LOOKUP','REMOVE_DOI'].includes(source) && !value.trim()} onClick={() => proposal.mutate()}>{proposal.isPending ? 'Resolving metadata...' : 'Compare Metadata'}</Button>
    {fileError && <p role="alert">{fileError}</p>}
    {error && <p role="alert">{error instanceof Error ? error.message : 'Metadata could not be updated. Your source has been preserved.'}</p>}
    {preview && <div aria-label="Metadata comparison">
      {preview.identityRelationship && <p>Publication identity: {preview.identityRelationship.replaceAll('_', ' ')}</p>}
      {identityBlocked && <p role="alert">The publication identity is ambiguous or different. Confirm the source identity with reliable metadata before applying this candidate.</p>}
      {preview.doiStatus && <p>DOI status: {preview.doiStatus.replaceAll('_', ' ')}</p>}
      <h4>Current &rarr; Imported</h4>
      <p>Citation status after suggested changes: {preview.assessment.status.replaceAll('_', ' ')}</p>
      {preview.assessment.issues.map((issue, i) => <p className="muted" key={i}>{issue.message}</p>)}
      {preview.duplicateProjectReferenceIds.length > 0 && <p role="alert">Another reference in this project has this DOI. Review Check Duplicates after confirming this paper&apos;s identity.</p>}
      {preview.changes.map(change => <label className="metadata-comparison-row" key={change.field}>
        <input type="checkbox" aria-label={`Apply ${change.field}`} checked={selected.includes(change.field)} disabled={pending || change.protectedValue && !replace} onChange={e => setSelected(e.target.checked ? [...selected, change.field] : selected.filter(f => f !== change.field))} />
        <span><strong>{change.field}</strong><br />{display(change.current)} &rarr; {display(change.proposed)}<br /><small>{change.currentSource} &rarr; {change.proposedSource}{!change.changed ? ' | confirms current value' : ''}{change.protectedValue ? ' | stronger current metadata' : ''}</small></span>
      </label>)}
      {preview.changes.some(c => c.protectedValue) && <label><input type="checkbox" checked={replace} onChange={e => { setReplace(e.target.checked); if (!e.target.checked) setSelected(selected.filter(f => !preview.changes.find(c => c.field === f)?.protectedValue)); }} /> Allow replacing stronger or user-confirmed values in this comparison</label>}
      {preview.identifierConflict && <label><input type="checkbox" checked={confirmDoi} onChange={e => setConfirmDoi(e.target.checked)} /> I confirm that the compared metadata belongs to this same publication.</label>}
      <div className="toolbar">
        <Button type="button" disabled={pending || !!identityBlocked || !selected.length || preview.identifierConflict && !confirmDoi} onClick={() => apply.mutate(selected)}>Apply Selected</Button>
        <Button type="button" variant="secondary" disabled={pending || !!identityBlocked || !preview.changes.some(c => !c.protectedValue || replace) || preview.identifierConflict && !confirmDoi} onClick={() => apply.mutate(preview.changes.filter(c => !c.protectedValue || replace).map(c => c.field))}>Apply All Available</Button>
        <Button type="button" variant="secondary" disabled={pending} onClick={() => { setPreview(null); apply.reset(); }}>Keep Current</Button>
      </div>
    </div>}
    {history.data && <details><summary>Metadata provenance and DOI candidates</summary>
      <p>DOI: {history.data.doiStatus.replaceAll('_', ' ')}</p>
      {history.data.candidates.map((candidate, index) => <p key={index}>{candidate.doi} | {candidate.location} | {candidate.status} | confidence {candidate.confidence}</p>)}
      {history.data.fields.map(field => <p key={field.field_name}>{field.field_name}: {field.source} | {field.verification_state} | {field.updated_at}</p>)}
      {history.data.corrections.map((change, index) => <p key={index}>{change.field_name}: {change.old_value} | {change.new_value} | {change.source} | {change.reason} | {change.created_at}</p>)}
    </details>}
    <p className="muted">Manual editing is available below. Saved manual values are user-confirmed; plausible bibliographic values are still required for final citations.</p>
  </section>;
}
