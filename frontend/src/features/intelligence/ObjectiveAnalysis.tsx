import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Link, useSearchParams } from 'react-router-dom';
import { StatisticalPlanner, RevisionStatus, SavedAnalysis } from './StatisticalPlanner';
import { intelligenceApi } from './api';
import { Card, Select } from '../../components/ui';
import { ErrorState } from '../../components/states';
import type { Dataset, ObjectiveAnalysis as Objective } from './types';
export function ObjectiveAnalysis({ projectId }: { projectId: string }) {
 const [params] = useSearchParams();
 const query = useQuery({ queryKey: ['analysis-intelligence', projectId], queryFn: () => intelligenceApi.analysis(projectId) });
 if (query.isPending) return <p role="status">Loading objective analysis...</p>;
 if (query.isError) return <ErrorState title="Objective analysis unavailable" error={query.error} />;
 return <div><h2>Objective analysis</h2><p>{query.data.projectType.replaceAll('_', ' ')}</p>{query.data.capabilities.length > 0 && <p>Workflow analysis areas: {query.data.capabilities.join(', ')}</p>}<p>Plans retain objective, dataset, variables and parameters in existing analysis runs. Creating a plan does not execute statistical analysis.</p>{query.data.objectives.map(o => <ObjectiveCard key={o.objectiveId} projectId={projectId} objective={o} datasets={query.data.datasets} selected={params.get('objectiveId') === o.objectiveId} />)}{!query.data.objectives.length && <p>Save project objectives in Project Work to begin objective analysis.</p>}{query.data.warnings.map(w => <p key={w}>{w}</p>)}</div>;
}
function ObjectiveCard({ projectId, objective: o, datasets, selected }: { projectId: string; objective: Objective; datasets: Dataset[]; selected: boolean }) {
 const [params] = useSearchParams();
 const [datasetId, setDataset] = useState(params.get('datasetId') ?? o.datasets[0]?.id ?? '');
 return <Card><article id={`objective-${o.objectiveId}`} aria-label={selected ? 'Selected objective' : undefined}><h3>{o.objective}</h3><p>Status: {o.status.replaceAll('_', ' ')}</p>{!o.datasets.length && <p>No dataset has been linked to this objective. Link a validated dataset before running empirical analysis.</p>}{o.datasets.map(d => <p key={d.id}>{d.name}: {d.status} / {d.records} records / {d.variables} variables <Link to={d.targetRoute}>Review dataset validation</Link></p>)}{o.status === 'FINDING_REQUIRED' && <p>Analysis is complete. An approved finding has not yet been documented.</p>}{o.runs.map(r => <details key={r.id}><summary>{r.title} / {r.status} / {r.resultCount} results / {r.findingCount} approved findings</summary><p>Run: {r.id} / Dataset: {r.datasetId} / {r.analysisType} / {r.executionTimestamp ?? 'Not executed'}</p><pre>{r.parametersJson}</pre><SavedAnalysis runId={r.id} projectId={projectId} objectiveId={o.objectiveId} planned={r.status === 'PLANNED'} />{r.status === 'COMPLETED' && <RevisionStatus runId={r.id} />}</details>)}<label>Choose dataset <Select value={datasetId} onChange={e => setDataset(e.target.value)}><option value="">Choose dataset</option>{datasets.filter(d => d.status === 'READY').map(d => <option value={d.id} key={d.id}>{d.name} / {d.status}</option>)}</Select></label><StatisticalPlanner key={datasetId} projectId={projectId} objectiveId={o.objectiveId} title={o.objective} datasetId={datasetId} /><Link to={`/app/projects/${projectId}/analysis?objectiveId=${o.objectiveId}&datasetId=${datasetId}&view=advanced`}>Advanced Analysis</Link></article></Card>;
}
