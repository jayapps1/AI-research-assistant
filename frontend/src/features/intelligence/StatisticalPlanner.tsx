import { useState } from 'react';
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { api } from '../../api/client';
import { analysisApi, datasetApi } from '../../api/endpoints';
import { Button, Select } from '../../components/ui';
import { ErrorState } from '../../components/states';
type Advice = { recommendedMethod: string | null; rationale: string; assumptions: string[]; warnings: string[]; blockingIssues: string[] };
type Result = { id: string; summary: string; resultPayloadJson: string; datasetRevisionId: string | null; resultOrigin: string };
const methods = ['DESCRIPTIVE', 'FREQUENCY', 'CROSSTAB', 'CHI_SQUARE', 'CORRELATION', 'T_TEST', 'PAIRED_T_TEST', 'ONE_WAY_ANOVA', 'LINEAR_REGRESSION'];
export function StatisticalPlanner({ projectId, objectiveId, title, datasetId }: { projectId: string; objectiveId: string; title: string; datasetId: string }) {
 const client = useQueryClient();
 const [ids, setIds] = useState<string[]>([]); const [intent, setIntent] = useState('ASSOCIATION'); const [paired, setPaired] = useState(false); const [method, setMethod] = useState(''); const [runId, setRunId] = useState('');
 const variables = useQuery({ queryKey: ['dataset-variables', datasetId], queryFn: () => datasetApi.variables(datasetId), enabled: !!datasetId });
 const recommend = useMutation({ mutationFn: () => api.post<Advice>(`/projects/${projectId}/statistical-recommendation/dataset`, { datasetId, variableIds: ids, intent, paired }).then(r => r.data), onSuccess: a => setMethod(a.recommendedMethod === 'ANOVA' ? 'ONE_WAY_ANOVA' : a.recommendedMethod === 'REGRESSION' ? 'LINEAR_REGRESSION' : a.recommendedMethod ?? '') });
 const create = useMutation({ mutationFn: () => analysisApi.createRun(projectId, { objectiveId, datasetId, title: title.slice(0, 220), analysisType: method, parametersJson: JSON.stringify({ variableIds: ids, alpha: 0.05, paired, missingDataPolicy: 'EXCLUDE_ANALYSIS_BY_ANALYSIS' }) }), onSuccess: run => { setRunId(String(run.id)); void client.invalidateQueries({ queryKey: ['analysis-intelligence', projectId] }); } });
 const execute = useMutation({ mutationFn: () => api.post<Result>(`/analysis-runs/${runId}/execute`).then(r => r.data), onSuccess: () => { void client.invalidateQueries({ queryKey: ['analysis-intelligence', projectId] }); void client.invalidateQueries({ queryKey: ['analysis-results', runId] }); } });
 return <div><p>Select variables in role order: outcome first, grouping variable or predictor second. Paired measures must belong to the same record.</p>{variables.data?.map(v => <label key={v.id}><input type="checkbox" checked={ids.includes(v.id)} disabled={!!runId} onChange={e => { setIds(e.target.checked ? [...ids, v.id] : ids.filter(id => id !== v.id)); recommend.reset(); setMethod(''); }} />{v.variableName} ({v.measurementLevel})</label>)}<p>Selected order: {ids.map(id => variables.data?.find(v => v.id === id)?.variableName).join(' -> ')}</p>
 <label>Analysis intent <Select value={intent} disabled={!!runId} onChange={e => { setIntent(e.target.value); recommend.reset(); setMethod(''); }}><option value="ASSOCIATION">Association</option><option value="COMPARE_GROUPS">Compare groups</option><option value="DESCRIBE">Describe</option><option value="PREDICT">Predict</option></Select></label>
 <label><input type="checkbox" checked={paired} disabled={!!runId} onChange={e => { setPaired(e.target.checked); recommend.reset(); setMethod(''); }} />Paired same-record measurements</label>
 <Button disabled={!ids.length || !!runId || recommend.isPending} onClick={() => recommend.mutate()}>Get backend recommendation</Button>
 {recommend.data && <div><p>{recommend.data.rationale}</p>{[...recommend.data.assumptions, ...recommend.data.warnings, ...recommend.data.blockingIssues].map((s, i) => <p key={i}>{s}</p>)}</div>}
 <label>Statistical method <Select value={method} disabled={!!runId} onChange={e => setMethod(e.target.value)}><option value="">Choose method</option>{methods.map(m => <option key={m} value={m}>{m.replaceAll('_', ' ')}</option>)}</Select></label>
 <p>Missing rows are excluded for the selected variables. &alpha; = 0.05. Assumptions require review.</p><Button disabled={!datasetId || !ids.length || !method || !!runId || create.isPending} onClick={() => create.mutate()}>Create objective analysis plan</Button>{runId && <Button disabled={execute.isPending || execute.isSuccess} onClick={() => execute.mutate()}>Execute analysis</Button>}
 {[variables.error, recommend.error, create.error, execute.error].filter(Boolean).map((error, i) => <ErrorState key={i} title="Analysis action failed" error={error} />)}
 {execute.data && <CalculatedResult result={execute.data} projectId={projectId} objectiveId={objectiveId} />}</div>;
}
function CalculatedResult({ result, projectId, objectiveId }: { result: Result; projectId: string; objectiveId: string }) {
 const finding = useMutation({ mutationFn: () => analysisApi.createFinding(projectId, { objectiveId, analysisResultIds: [result.id], type: 'OTHER', title: result.summary, findingText: `${result.summary}\n${result.resultPayloadJson}`, origin: 'USER' }) });
 return <div><h4>{result.summary}</h4><p>Origin: {result.resultOrigin} / {result.datasetRevisionId ? 'Immutable dataset revision captured' : 'Legacy result \u2014 immutable dataset revision was not captured.'}</p><ResultValues payload={result.resultPayloadJson} /><Button disabled={finding.isPending || finding.isSuccess} onClick={() => finding.mutate()}>Create finding for review</Button>{finding.isSuccess && <p>Finding saved for review.</p>}{finding.isError && <ErrorState title="Finding failed" error={finding.error} />}</div>;
}
function ResultValues({ payload }: { payload: string }) {
 let data: Record<string, unknown>;
 try { data = JSON.parse(payload); } catch { return <p>{payload}</p>; }
 const labels: Record<string, string> = { CHI_SQUARE: 'Chi-Square Test of Independence', T_TEST: 'Welch Independent-Samples T-Test', PAIRED_T_TEST: 'Paired-Samples T-Test', ONE_WAY_ANOVA: 'One-Way ANOVA', CORRELATION: 'Pearson Correlation', LINEAR_REGRESSION: 'Simple Linear Regression' };
 return <><h4>{labels[String(data.method)] ?? String(data.method ?? 'Analysis result')}</h4>
 <p>{data.statistic !== undefined && `Statistic = ${String(data.statistic)} / `}{data.df !== undefined && `df = ${String(data.df)} / `}{data.pValue !== undefined && `p = ${String(data.pValue)} / `}{data.n !== undefined && `N = ${String(data.n)}`}</p>
 {typeof data.significant === 'boolean' && <p>{data.significant ? 'Statistically significant' : 'Not statistically significant'} at &alpha; = {String(data.alpha)}</p>}
 <dl>{Object.entries(data).map(([key, value]) => <div key={key}><dt>{key.replaceAll('_', ' ')}</dt><dd><ResultValue value={value} /></dd></div>)}</dl></>;
}
function ResultValue({ value }: { value: unknown }) {
 if (value === null || value === undefined) return <>Unavailable</>;
 if (Array.isArray(value)) {
  if (!value.length) return <>None</>;
  if (value.every(v => Array.isArray(v))) return <table><tbody>{value.map((row: unknown[], i) => <tr key={i}>{row.map((v, j) => <td key={j}><ResultValue value={v} /></td>)}</tr>)}</tbody></table>;
  if (value.every(v => v && typeof v === 'object')) {
   const keys = [...new Set(value.flatMap(v => Object.keys(v)))];
   return <table><thead><tr>{keys.map(k => <th key={k}>{k}</th>)}</tr></thead><tbody>{value.map((row, i) => <tr key={i}>{keys.map(k => <td key={k}><ResultValue value={row[k]} /></td>)}</tr>)}</tbody></table>;
  }
  return <ul>{value.map((v, i) => <li key={i}><ResultValue value={v} /></li>)}</ul>;
 }
 if (typeof value === 'object') return <dl>{Object.entries(value).map(([k, v]) => <div key={k}><dt>{k}</dt><dd><ResultValue value={v} /></dd></div>)}</dl>;
 return <>{String(value)}</>;
}
export function RevisionStatus({ runId }: { runId: string }) {
 const status = useQuery({ queryKey: ['revision-status', runId], queryFn: () => api.get<{ message: string; analysisRevision?: number; currentDatasetRevision?: number }>(`/analysis-runs/${runId}/revision-status`).then(r => r.data) });
 return <div><p>{status.data?.message}</p>{status.data?.analysisRevision && <p>Analysis revision: R{status.data.analysisRevision} / Current dataset revision: R{status.data.currentDatasetRevision}</p>}</div>;
}

export function SavedAnalysis({ runId, projectId, objectiveId, planned }: { runId: string; projectId: string; objectiveId: string; planned: boolean }) {
 const client = useQueryClient();
 const results = useQuery({ queryKey: ['analysis-results', runId], queryFn: () => api.get<Result[]>(`/analysis-runs/${runId}/results`).then(r => r.data) });
 const execute = useMutation({ mutationFn: () => api.post(`/analysis-runs/${runId}/execute`), onSuccess: () => { void client.invalidateQueries({ queryKey: ['analysis-results', runId] }); void client.invalidateQueries({ queryKey: ['analysis-intelligence', projectId] }); void client.invalidateQueries({ queryKey: ['revision-status', runId] }); } });
 return <div>{planned && <Button disabled={execute.isPending || execute.isSuccess} onClick={() => execute.mutate()}>Execute saved plan</Button>}{execute.isError && <ErrorState title="Execution failed" error={execute.error} />}{results.data?.map(result => <CalculatedResult key={result.id} result={result} projectId={projectId} objectiveId={objectiveId} />)}</div>;
}
