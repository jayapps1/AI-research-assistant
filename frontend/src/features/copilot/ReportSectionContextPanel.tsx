import { useEffect, useMemo } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { Button } from '../../components/ui';
import { copilotApi } from './api';
import { openProjectCopilot, publishCopilotContext } from './context';
import type { CopilotSelection } from './types';
export function ReportSectionContextPanel({ projectId, reportId, chapterId, sectionId, onDraft }: { projectId: string; reportId: string; chapterId?: string; sectionId: string; onDraft: () => void }) {
 const selection = useMemo<CopilotSelection>(() => ({ area: 'REPORT', reportId, chapterId, sectionId }), [reportId, chapterId, sectionId]);
 useEffect(() => publishCopilotContext(projectId, selection), [projectId, selection]);
 const query = useQuery({ queryKey: ['copilot-context', projectId, selection], queryFn: () => copilotApi.context(projectId, selection), enabled: !!projectId && !!sectionId, staleTime: 10_000 });
 if (query.isPending) return <p aria-live="polite">Loading section project sources...</p>;
 if (query.isError) return <details className="report-project-context"><summary>Project sources unavailable</summary><Button onClick={() => query.refetch()}>Retry section context</Button></details>;
 const context = query.data;
 return <details className="report-project-context"><summary>Project sources ? {context.sectionReadiness?.status.replaceAll('_', ' ') ?? 'Readiness not measured'}</summary>
  <p>Project readiness: {context.projectReadiness === null ? 'Not measured' : `${context.projectReadiness}%`} / Report readiness: {context.reportReadiness === null ? 'Not measured' : `${context.reportReadiness}%`}</p>
  {context.sourcesChangedSinceSectionSave && <p role="status">Project sources changed after this section was saved. Review updates before revising the report.</p>}
  {context.templateRequirements.map(t => <p key={t.key}><strong>{t.heading}</strong>: {t.evidenceExpectations.join(', ') || 'Use the section guidance and saved project facts.'}</p>)}
  <p>{context.facts.length} relevant saved facts / {context.evidence.length} relevant evidence items / {context.availableDocuments.length} available source documents</p>
  {context.testing.defined > 0 && <p>Testing: {context.testing.defined} defined; {context.testing.executed} executed; {context.testing.passed} passed; {context.testing.failed} failed; {context.testing.notExecuted} not executed; {context.testing.withEvidence} with evidence.</p>}
  {context.sectionReadiness?.prerequisites.map((p, i) => <p key={i}>{p}</p>)}
  {context.warnings.map((p, i) => <p key={i}>{p}</p>)}
  <div className="toolbar"><Button type="button" variant="secondary" onClick={() => openProjectCopilot(projectId, selection)}>Open Copilot for this section</Button><Button type="button" variant="secondary" onClick={onDraft}>Open section draft assistant</Button><Link to={`/app/projects/${projectId}/research?module=EVIDENCE`}>Evidence &amp; Figures</Link></div>
  <details><summary>Deterministic next steps</summary>{context.nextBestActions.map(a => <p key={a.id}><Link to={a.targetRoute}>{a.title}</Link></p>)}</details>
 </details>;
}
