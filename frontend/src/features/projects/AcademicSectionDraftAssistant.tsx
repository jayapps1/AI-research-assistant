import { TemporaryVisualReferences, type SelectedVisualReference } from './TemporaryVisualReferences';
import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { documentApi, reportApi } from '../../api/endpoints';
import { GeneratedSectionPreview } from './GeneratedSectionPreview';
import { validateGenerationInstructions } from './AcademicCommandRegistry';
import { TemporaryGenerationInstructions } from './TemporaryGenerationInstructions';
import { Button, Modal, Select } from '../../components/ui';
import { pageContent } from '../../utils/collections';
import type { GeneratedDraftResponse, GenerateSectionRequest, SubsectionDraftResponse } from '../../types/api';

function DraftAssistantForSection({ section, chapterTitle, projectId, hasContent, onClose, onSaved }: {
  section: Record<string, unknown>; chapterTitle: string; projectId: string; hasContent: boolean;
  onClose: () => void; onSaved: () => void;
}) {
  const sectionId = String(section.id);
  const [instructions, setInstructions] = useState('');
  const [visualReferences, setVisualReferences] = useState<SelectedVisualReference[]>([]);
  const [visualBusy, setVisualBusy] = useState(false);
  const [scope, setScope] = useState<'ALL_PROJECT_DOCUMENTS' | 'SELECTED_DOCUMENTS'>('ALL_PROJECT_DOCUMENTS');
  const [selected, setSelected] = useState<string[]>([]);
  const [preview, setPreview] = useState<{ result: GeneratedDraftResponse; revision: number } | null>(null);
  const [error, setError] = useState('');
  const [errorDetails, setErrorDetails] = useState('');
  const [confirmReplace, setConfirmReplace] = useState(false);
  const [parentIntroduction, setParentIntroduction] = useState(false);
  const [subsectionDrafts, setSubsectionDrafts] = useState<Array<SubsectionDraftResponse & { saved?: boolean }> | null>(null);
  const queryClient = useQueryClient();
  const capabilities = useQuery({ queryKey: ['section-generation-capabilities', sectionId], queryFn: () => reportApi.generationCapabilities(sectionId) });
  const isContainer = capabilities.data?.hierarchyRole === 'STRUCTURAL_CONTAINER';
  const needsSources = capabilities.data?.requiresSourceRetrieval === true || /^\s*\/(?:cite|citation|reference)(?:\s|$)/im.test(instructions);
  const documents = useQuery({ queryKey: ['draft-sources', projectId], queryFn: () => documentApi.list(projectId, 0, 100, { status: 'READY' }), enabled: needsSources });
  const showError = (cause: unknown) => {
    const e = cause as { message?: string; code?: string; requestId?: string; correlationId?: string; response?: { data?: { message?: string; code?: string; requestId?: string; correlationId?: string }; headers?: Record<string, string> } };
    const data = e.response?.data;
    const id = data?.requestId || data?.correlationId || e.requestId || e.correlationId || e.response?.headers?.['x-correlation-id'] || e.response?.headers?.['x-request-id'];
    const code=data?.code || e.code || 'GENERATION_ERROR';
    setError(code==='UNKNOWN_GENERATION_COMMAND' ? 'This command is not currently available. Choose a command from Quick insert and retry.' : data?.message || e.message || 'Generation could not complete. Your instructions are preserved; please retry.');
    setErrorDetails(`${code}${id ? ` ? Request ${id}` : ''}`);
    if (id) console.warn('Section draft request failed', { correlationId: id, code: data?.code || e.code });
  };
  const validation = capabilities.data ? validateGenerationInstructions(instructions, capabilities.data.supportedCommands ?? []) : undefined;
  const request = (mode: GenerateSectionRequest['applyMode']): GenerateSectionRequest => {
    if(validation)throw new Error(validation);
    return ({
    targetNodeId: sectionId, targetNodeTitle: String(section.heading || section.type || ''),
    sourceScope: needsSources ? scope : 'NONE',
    documentIds: needsSources && scope === 'SELECTED_DOCUMENTS' ? selected : undefined,
    instructions: instructions.trim() || undefined, applyMode: mode,
    visualReferenceIds: visualReferences.filter(r => r.enabled).map(r => r.id),
    generationType: isContainer ? 'PARENT_INTRODUCTION' : undefined,
  });
  };
  const generate = useMutation({
    mutationFn: (mode: GenerateSectionRequest['applyMode']) => reportApi.generateSection(sectionId, request(mode)),
    onMutate: () => { setError(''); return Number(section.revisionNumber || 0); },
    onSuccess: (result, mode, revision) => {
      if (mode === 'PREVIEW') setPreview({ result, revision });
      else onSaved();
    }, onError: showError,
  });
  const save = useMutation({
    mutationFn: () => reportApi.saveGeneratedPreview(sectionId, preview!.result.previewQueryId!, preview!.revision),
    onMutate: () => setError(''), onSuccess: onSaved, onError: showError,
  });
  const generateChildren = useMutation({
    mutationFn: () => reportApi.generateSubsections(sectionId, request('PREVIEW')),
    onMutate: () => setError(''), onSuccess: setSubsectionDrafts, onError: showError,
  });
  const retryChild = useMutation({
    mutationFn: (child: SubsectionDraftResponse) => reportApi.generateSection(child.sectionId, { ...request('PREVIEW'), targetNodeId: child.sectionId, targetNodeTitle: child.title, generationType: undefined }),
    onMutate: () => setError(''), onError: showError,
    onSuccess: (draft, child) => setSubsectionDrafts(rows => rows?.map(row => row.sectionId === child.sectionId ? { ...row, draft, errorCode: undefined, errorMessage: undefined } : row) || null),
  });
  const saveChildren = useMutation({
    mutationFn: async () => {
      const remaining = [...(subsectionDrafts || [])];
      for (let i = 0; i < remaining.length; i++) {
        const child = remaining[i];
        if (!child.saved && child.draft?.previewQueryId) {
          await reportApi.saveGeneratedPreview(child.sectionId, child.draft.previewQueryId, child.expectedRevision);
          remaining[i] = { ...child, saved: true }; setSubsectionDrafts([...remaining]);
          queryClient.invalidateQueries({ queryKey: ['report-sections'] });
        }
      }
      return remaining;
    }, onMutate: () => setError(''), onError: showError,
    onSuccess: rows => { if (rows.every(row => row.saved)) onSaved(); },
  });
  const repair = useMutation({
    mutationFn: () => reportApi.repairObjectiveHierarchy(sectionId, capabilities.data!.revisionNumber!),
    onMutate: () => setError(''), onError: showError,
    onSuccess: () => {
      for (const key of ['report-final-document', 'report-preview', 'section-generation-capabilities']) queryClient.invalidateQueries({ queryKey: [key] });
      onSaved();
    },
  });
  const busy = visualBusy || generate.isPending || save.isPending || generateChildren.isPending || retryChild.isPending || saveChildren.isPending || repair.isPending;
  const noSelection = needsSources && scope === 'SELECTED_DOCUMENTS' && selected.length === 0;
  const blocked = busy || !capabilities.data || noSelection || Boolean(validation);
  return <Modal title="AI Section Draft Assistant" open onClose={onClose} closeDisabled={busy} className="section-draft-modal" footer={<div className="draft-actions">
        <Button type="button" variant="secondary" disabled={busy} onClick={onClose}>Cancel</Button>
        {subsectionDrafts ? <>
          <Button type="button" variant="secondary" disabled={busy} onClick={() => setSubsectionDrafts(null)}>Back/Edit Instructions</Button>
          <Button type="button" disabled={busy || !subsectionDrafts.some(child => child.draft?.previewQueryId && !child.saved)} onClick={() => saveChildren.mutate()}>{saveChildren.isPending ? 'Saving subsections...' : 'Save Subsections'}</Button>
        </> : preview ? <>
          <Button type="button" variant="secondary" disabled={blocked} onClick={() => generate.mutate('PREVIEW')}>{generate.isPending ? 'Generating preview...' : 'Regenerate'}</Button>
          <Button type="button" variant="secondary" disabled={busy} onClick={() => setPreview(null)}>Back/Edit Instructions</Button>
          <Button type="button" disabled={busy || !preview.result.previewQueryId} onClick={() => save.mutate()}>{save.isPending ? 'Saving...' : 'Save to Section'}</Button>
        </> : isContainer && !parentIntroduction ? <>
          <Button type="button" disabled={blocked || !capabilities.data?.eligibleSubsectionCount || (hasContent && !capabilities.data?.parentIntroductionAllowed)} onClick={() => generateChildren.mutate()}>{generateChildren.isPending ? 'Generating subsections...' : 'Generate Subsections'}</Button>
          {capabilities.data?.parentIntroductionAllowed && <Button type="button" variant="secondary" disabled={blocked} onClick={() => setParentIntroduction(true)}>Generate Parent Introduction</Button>}
        </> : <>
          {isContainer && <Button type="button" variant="secondary" disabled={busy} onClick={() => setParentIntroduction(false)}>Back to Subsections</Button>}
          <Button type="button" variant="secondary" disabled={blocked} onClick={() => generate.mutate('PREVIEW')}>{generate.isPending ? 'Generating preview...' : parentIntroduction ? 'Generate Introduction Preview' : 'Generate Preview'}</Button>
          {hasContent && <Button type="button" variant="secondary" disabled={blocked} onClick={() => generate.mutate('APPEND')}>Append & Save</Button>}
          <Button type="button" disabled={blocked || (hasContent && !confirmReplace)} onClick={() => generate.mutate('REPLACE')}>{generate.isPending ? 'Generating...' : 'Generate & Save'}</Button>
        </>}
      </div>}>
    <div className="form" aria-busy={busy}>
      <section className="draft-target" aria-label="Target destination">
        <span className="draft-label">Target destination</span>
        <strong>{String(section.heading || section.type || 'Selected section')}</strong>
        <span className="muted">{chapterTitle}</span>
        <dl className="draft-context">
          <div><dt>Document type</dt><dd>{capabilities.data?.documentType?.replaceAll('_',' ') || 'Academic document'}</dd></div>
          <div><dt>Generation policy</dt><dd>{(capabilities.data?.generationPolicy || String(section.generationPolicy || '')).replaceAll('_',' ')}</dd></div>
        </dl>
      </section>
      {capabilities.isPending && <p role="status">Loading generation policy...</p>}
      {capabilities.isError && <p role="alert">Unable to load generation policy. Reopen the assistant to retry.</p>}
      {isContainer && <div className="alert info" aria-label="Section hierarchy">
        <strong>This section contains {capabilities.data?.children?.length} subsections.</strong>
        <ul>{capabilities.data?.children?.map(child => <li key={child.id}>{child.sectionNumber} {child.title}{child.hasContent ? ' (content preserved)' : ''}</li>)}</ul>
        <p>Subsections are generated independently into their own nodes. Only empty AI-enabled leaves are included. Each generation uses normal AI credits; saving previews uses no additional generation credits.</p>
        {capabilities.data?.contentReviewMessage && <p>{capabilities.data.contentReviewMessage}</p>}
        {capabilities.data?.objectiveRepairAvailable && <>
          <p>Existing AI-generated objectives can be moved into the matching empty children. A recovery snapshot is saved first.</p>
          <Button type="button" variant="secondary" disabled={busy} onClick={() => repair.mutate()}>Repair Objective Placement</Button>
        </>}
      </div>}
      {!preview && !subsectionDrafts && <>
        {needsSources ? <>
          <label>Source Retrieval Scope<Select aria-label="Source Retrieval Scope" value={scope} onChange={e => setScope(e.target.value as typeof scope)}>
            <option value="ALL_PROJECT_DOCUMENTS">All Indexed Project Sources</option>
            <option value="SELECTED_DOCUMENTS">Selected Sources</option>
          </Select></label>
          {scope === 'SELECTED_DOCUMENTS' && <div aria-label="Selected Sources">
            {documents.isPending && <p role="status">Loading sources...</p>}
            {documents.isError && <p role="alert">Unable to load sources.</p>}
            {pageContent(documents.data).map(doc => <label key={doc.id} style={{ display: 'block' }}>
              <input type="checkbox" checked={selected.includes(doc.id)} onChange={e => setSelected(ids => e.target.checked ? [...ids, doc.id] : ids.filter(id => id !== doc.id))} /> {doc.title || doc.filename || 'Research source'}
            </label>)}
            {noSelection && <p>Select at least one indexed source.</p>}
          </div>}
        </> : capabilities.data && <details className="draft-basis"><summary>Generation Basis</summary><ul>{capabilities.data.generationBasis.map(basis => <li key={basis}>{basis}</li>)}</ul></details>}
        <TemporaryGenerationInstructions value={instructions} onChange={setInstructions}
          sectionPurpose={capabilities.data?.semanticPurpose || String(section.semanticPurpose || section.type || '')}
          visualReferences={<TemporaryVisualReferences projectId={projectId} sectionId={sectionId} value={visualReferences} onChange={setVisualReferences} disabled={busy} onBusy={setVisualBusy} />}
          guidance={capabilities.data?.guidance} commands={capabilities.data?.supportedCommands} disabled={busy} />
        {validation && <p role="alert" className="alert info">{validation}</p>}
        {hasContent && <label><input type="checkbox" checked={confirmReplace} onChange={e => setConfirmReplace(e.target.checked)} /> Confirm replacement of existing section content for Generate & Save</label>}
      </>}
      {error && <div role="alert" className="alert danger">{error}{errorDetails && <details><summary>Technical details</summary>{errorDetails}</details>}</div>}
      {subsectionDrafts && <section aria-label="Subsection previews">
        {subsectionDrafts.map(child => <section key={child.sectionId} aria-label={`${child.title} preview`}>
          <h3>{child.title}</h3>
          {child.errorMessage && <p role="alert">{child.errorCode}: {child.errorMessage}</p>}
          {child.errorCode && <Button type="button" variant="secondary" disabled={busy} onClick={() => retryChild.mutate(child)}>Retry {child.title}</Button>}
          {child.draft && <GeneratedSectionPreview draft={child.draft} label={`${child.title} draft`} />}
          {child.saved && <p>Saved to its subsection.</p>}
          {child.draft?.citations?.some(citation => !citation.metadataComplete) && <p>Citation metadata needs review. <a href="/app/references">Review Citation Metadata</a></p>}
        </section>)}
        <p>The parent body is preserved. Successful drafts can be saved without generating them again.</p>
      </section>}
      {preview && <section aria-label="Generated Draft Preview">
        <h3>Generated Draft</h3>
        <GeneratedSectionPreview draft={preview.result} label="Generated draft preview" />
        <h4>Citations / source status</h4>
        {preview.result.citations?.length ? <ul>{preview.result.citations.map((citation, i) => <li key={`${citation.documentId}-${i}`}>
          {citation.documentTitle || 'Research source'} - {citation.metadataComplete ? citation.formattedCitation || 'Metadata available' : 'Citation metadata needs review'}
        </li>)}</ul> : <p>No scholarly citations returned.</p>}
        <a href="/app/references">Review Citation Metadata</a>
        {preview.result.retrievalSummary && <p>{preview.result.retrievalSummary.documentCount} sources; {preview.result.retrievalSummary.evidenceCount} evidence passages.</p>}
        {hasContent && <p>Save to Section replaces the current section with this reviewed draft.</p>}
      </section>}

    </div>
  </Modal>;
}

export function AcademicSectionDraftAssistant(props: Parameters<typeof DraftAssistantForSection>[0]) {
  return <DraftAssistantForSection key={String(props.section.id)} {...props} />;
}
