import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { intelligenceApi } from './api';
import { Card } from '../../components/ui';
export function ProjectReadiness({ projectId, compact = false }: { projectId: string; compact?: boolean }) {
 const query = useQuery({ queryKey: ['project-readiness', projectId], queryFn: () => intelligenceApi.readiness(projectId), enabled: !!projectId });
 if (query.isPending) return <p aria-live="polite">Loading project readiness...</p>;
 if (query.isError) return <p role="alert">Readiness unavailable. <button onClick={() => query.refetch()}>Retry readiness</button></p>;
 const data = query.data;
 return <Card><h2>Project readiness</h2><p>{data.overallReadiness === null ? 'Not measured' : `${data.overallReadiness}%`} / Report: {data.reportReadiness === null ? 'Not measured' : `${data.reportReadiness}%`}</p><p>{data.blockingIssueCount} blocking issues / {data.warningCount} warnings</p>
 <h3>Recommended next steps</h3>{data.nextActions.length ? <ol>{data.nextActions.slice(0, compact ? 1 : 5).map(a => <li key={a.id}><Link to={a.targetRoute}>{a.title}</Link> <small>{a.priority}</small><p>{a.description}</p></li>)}</ol> : <p>No outstanding actions detected by the current rules.</p>}
 {compact ? <Link to={`/app/projects/${projectId}/analysis?view=readiness`}>Review readiness</Link> : <><p>{data.calculation}</p>{data.categories.map(c => <details key={c.key}><summary>{c.label} ? {c.percent === null ? 'Not measured' : `${c.percent}%`} ({c.required ? 'required' : 'optional'})</summary><p>{c.completedItems} of {c.requiredItems} declared checks complete.</p><ul>{c.missingItems.map((item, i) => <li key={i}>{item}</li>)}</ul></details>)}<details><summary>Readiness issues</summary>{data.issues.map((i, n) => <p key={`${i.code}:${n}`}><strong>{i.severity}: {i.title}</strong> ? {i.message} <Link to={i.targetRoute}>{i.recommendedAction}</Link></p>)}</details><details><summary>Section readiness</summary>{data.sections.map(s => <article key={s.sectionId}><Link to={s.targetRoute}>{s.heading}</Link>: {s.status}<ul>{s.prerequisites.map((p, i) => <li key={i}>{p}</li>)}</ul></article>)}</details></>}
 </Card>;
}
export function ProjectTraceability({ projectId }: { projectId: string }) {
 const query = useQuery({ queryKey: ['project-traceability', projectId], queryFn: () => intelligenceApi.traceability(projectId) });
 if (query.isPending) return <p role="status">Loading traceability...</p>;
 if (query.isError) return <p role="alert">Traceability unavailable. <button onClick={() => query.refetch()}>Retry traceability</button></p>;
 return <div><h2>Project traceability</h2>{query.data.rows.map(row => <Card key={row.objectiveId}><h3>{row.objective}</h3>{row.entities.map(e => <p key={e.id}>{e.type.replaceAll('_', ' ')}: {e.label} / {e.status}</p>)}{row.warnings.map(w => <p className="alert warning" key={w}>{w}</p>)}<Link to={`/app/projects/${projectId}/analysis?objectiveId=${row.objectiveId}`}>Open objective analysis</Link></Card>)}{!query.data.rows.length && <p>No objectives have been saved.</p>}<details><summary>Unlinked project records ({query.data.unlinkedEntities.length})</summary>{query.data.unlinkedEntities.map(e => <p key={e.id}>{e.type}: {e.label}</p>)}</details></div>;
}
