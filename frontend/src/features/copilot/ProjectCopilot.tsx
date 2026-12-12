import { useEffect, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useLocation, Link } from 'react-router-dom';
import * as Dialog from '@radix-ui/react-dialog';
import { Button, Select, Textarea } from '../../components/ui';
import { ErrorState } from '../../components/states';
import { AssistantResponse, AssistantSources } from '../../components/AssistantResponse';
import { copilotApi } from './api';
import { selectionFromRoute } from './context';
import type { CopilotActionType, CopilotSelection } from './types';
import './copilot.css';
export function ProjectCopilot({ projectId }: { projectId: string }) {
 return <ScopedCopilot key={projectId} projectId={projectId} />;
}
function ScopedCopilot({ projectId }: { projectId: string }) {
 const location = useLocation(); const client = useQueryClient();
 const routeKey = location.pathname + location.search;
 const [open, setOpen] = useState(false);
 const [published, setPublished] = useState<{ route: string; selection: CopilotSelection } | null>(null);
 const [question, setQuestion] = useState(''); const [conversationId, setConversationId] = useState<string>();
 const [sourceScope, setSourceScope] = useState<'PROJECT_ALL_DOCUMENTS' | 'SELECTED_DOCUMENTS'>('PROJECT_ALL_DOCUMENTS');
 const [includeSources, setIncludeSources] = useState(false); const [documentIds, setDocuments] = useState<string[]>([]);
 const [mobile, setMobile] = useState(() => typeof window.matchMedia === 'function' && window.matchMedia('(max-width: 767px)').matches);
 useEffect(() => { if (typeof window.matchMedia !== 'function') return; const media = window.matchMedia('(max-width: 767px)'); const change = () => setMobile(media.matches); media.addEventListener('change', change); return () => media.removeEventListener('change', change); }, []);
 useEffect(() => {
  const listener = (event: Event) => { const detail = (event as CustomEvent<{ projectId: string; selection: CopilotSelection; open: boolean }>).detail;
   if (detail.projectId !== projectId) return;
   setPublished({ route: routeKey, selection: detail.selection }); if (detail.open) setOpen(true);
  };
  window.addEventListener('project-copilot-context', listener); return () => window.removeEventListener('project-copilot-context', listener);
 }, [projectId, routeKey]);
 const current = published?.route === routeKey ? published.selection : selectionFromRoute(location.pathname, location.search);
 const selection: CopilotSelection = { ...current, includeSources, sourceScope, documentIds };
 const contextKey = JSON.stringify(selection);
 const context = useQuery({ queryKey: ['copilot-context', projectId, selection], queryFn: () => copilotApi.context(projectId, selection), enabled: open, staleTime: 10_000 });
 const ask = useMutation({
  mutationFn: ({ action, requestContext }: { action: CopilotActionType; requestContext: CopilotSelection }) => copilotApi.ask(projectId, { context: requestContext, conversationId, action, question }),
  onSuccess: answer => { setConversationId(answer.conversationId); void client.invalidateQueries({ queryKey: ['rag-conversations', projectId] }); if (context.data) void client.invalidateQueries({ queryKey: ['billing', context.data.project.workspaceId, 'ai-credits'] }); void client.invalidateQueries({ queryKey: ['ai-usage', projectId] }); },
 });
 const answerMatches = ask.variables && JSON.stringify(ask.variables.requestContext) === contextKey;
 return <Dialog.Root open={open} onOpenChange={setOpen} modal={mobile}>
  <Dialog.Trigger asChild><Button type="button" variant="secondary" className="copilot-launcher" aria-label="Open AI Copilot">AI Copilot</Button></Dialog.Trigger>
  <Dialog.Portal>{mobile && <Dialog.Overlay className="copilot-overlay" />}<Dialog.Content className="copilot-drawer" aria-describedby="copilot-description" onInteractOutside={event => { if (!mobile) event.preventDefault(); }}>
   <header className="copilot-header"><Dialog.Title>AI Copilot</Dialog.Title><Dialog.Close asChild><Button type="button" variant="secondary" aria-label="Close AI Copilot">Close</Button></Dialog.Close></header>
   <Dialog.Description id="copilot-description">Contextual assistance. Report edits stay in the report editor.</Dialog.Description>
   {context.isPending && <p role="status">Loading project context...</p>}
   {context.isError && <ErrorState title="Copilot context unavailable" error={context.error} onRetry={() => context.refetch()} />}
   {context.data && !context.isError && <>
    <div className="copilot-context"><strong>{context.data.project.title}</strong><p>Working with: {context.data.contextLabel}</p><small>{context.data.project.templateName} / {context.data.project.workspaceType.replaceAll('_', ' ')}</small><p>{context.data.evidence.length} relevant evidence items / {context.data.availableDocuments.length} available sources</p></div>
    <details><summary>Verified project context</summary>{context.data.facts.map((f, i) => <p key={i}><strong>{f.label}:</strong> {f.value}</p>)}{context.data.datasets.map(d => <p key={d.id}>{d.name}: {d.status} / {d.records} records / {d.variables} variables</p>)}<p>{context.data.empiricalResults.length} completed result records</p>{context.data.testing.defined > 0 && <p>Tests: {context.data.testing.defined} defined, {context.data.testing.executed} executed, {context.data.testing.passed} passed, {context.data.testing.failed} failed, {context.data.testing.notExecuted} not executed, {context.data.testing.withEvidence} with evidence.</p>}</details>
    <details><summary>Readiness and next steps (0 AI credits)</summary><p>Project: {context.data.projectReadiness ?? 'Not measured'} / Report: {context.data.reportReadiness ?? 'Not measured'}</p>{context.data.nextBestActions.map(a => <p key={a.id}><Link to={a.targetRoute}>{a.title}</Link></p>)}</details>
    {context.data.warnings.map((w, i) => <p className="alert warning" key={i}>{w}</p>)}
    <div className="copilot-actions">{context.data.actions.filter(a => !a.providerBacked).map((a, i) => a.available && a.targetRoute ? <Link key={i} to={a.targetRoute} onClick={() => { if (a.type === 'OPEN_SECTION_ASSISTANT' || a.type === 'OPEN_STUDIO') setOpen(false); }}>{a.label}</Link> : <p key={i}>{a.label}: {a.unavailableReason}</p>)}</div>
    <label><input type="checkbox" checked={includeSources} onChange={e => setIncludeSources(e.target.checked)} /> Include literature sources</label>
    {includeSources && <><label htmlFor={`copilot-scope-${projectId}`}>Source scope</label><Select id={`copilot-scope-${projectId}`} value={sourceScope} onChange={e => setSourceScope(e.target.value as typeof sourceScope)}><option value="PROJECT_ALL_DOCUMENTS">All project documents</option><option value="SELECTED_DOCUMENTS">Selected documents</option></Select>{sourceScope === 'SELECTED_DOCUMENTS' && <><label htmlFor={`copilot-documents-${projectId}`}>Selected source documents</label><Select id={`copilot-documents-${projectId}`} multiple value={documentIds} onChange={e => setDocuments(Array.from(e.currentTarget.selectedOptions).map(o => o.value).slice(0, 20))}>{context.data.availableDocuments.map(d => <option key={d.id} value={d.id}>{d.title}</option>)}</Select></>}</>}
    <label htmlFor={`copilot-question-${projectId}`}>Your question</label><Textarea id={`copilot-question-${projectId}`} value={question} maxLength={4000} onChange={e => setQuestion(e.target.value)} placeholder="Ask about the saved project context" />
    <p className="muted">AI answers use your existing credit balance. Usage depends on the provider and request; no exact cost is assumed.</p>
    <div className="copilot-actions">{context.data.actions.filter(a => a.providerBacked).map((a, i) => <span key={i}><Button disabled={!a.available || !question.trim() || ask.isPending || includeSources && sourceScope === 'SELECTED_DOCUMENTS' && !documentIds.length} title={a.unavailableReason ?? undefined} onClick={() => ask.mutate({ action: a.type, requestContext: selection })}>{a.label}</Button>{!a.available && <small>{a.unavailableReason}</small>}</span>)}</div>
   </>}
   {ask.isPending && <p role="status">{includeSources ? 'Retrieving sources and generating an answer...' : 'Generating from project context...'}</p>}
   {ask.isError && answerMatches && <ErrorState title="Copilot request failed; your question and selection are preserved" error={ask.error} />}
   {ask.data && answerMatches && <section aria-label="Copilot answer"><AssistantResponse content={ask.data.answer ?? ''} /><AssistantSources sources={ask.data.citations ?? []} renderSource={(citation, index) => <p><strong>[{citation.number ?? index + 1}] {citation.documentTitle ?? citation.documentCode ?? citation.docCode ?? 'Source'}</strong> / Page {citation.pageNumber ?? citation.page ?? 'Not recorded'}<br />{citation.supportingExcerpt ?? citation.snippet ?? citation.quote}</p>} /><p>Review this answer before using it. Nothing was saved into your report.</p></section>}
  </Dialog.Content></Dialog.Portal>
 </Dialog.Root>;
}
