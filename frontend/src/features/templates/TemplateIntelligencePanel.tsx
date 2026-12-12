import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { templateIntelligenceApi } from '../../api/endpoints';
import { Button } from '../../components/ui';
import type { TemplateImpact } from '../../types/api';

export function TemplateIntelligencePanel({ projectId }: { projectId: string }) {
  const client = useQueryClient();
  const [impact, setImpact] = useState<TemplateImpact | null>(null);
  const [message, setMessage] = useState('');
  const recommendations = useQuery({ queryKey: ['template-recommendations', projectId], queryFn: () => templateIntelligenceApi.recommendations(projectId) });
  const workflow = useQuery({ queryKey: ['workflow-descriptor', projectId], queryFn: () => templateIntelligenceApi.workflow(projectId) });
  const preview = useMutation({ mutationFn: (id: string) => templateIntelligenceApi.preview(projectId, id), onSuccess: setImpact });
  const apply = useMutation({ mutationFn: (id: string) => templateIntelligenceApi.apply(projectId, id), onSuccess: async result => {
    setImpact(null); setMessage(result.preservationMessage);
    await Promise.all(['template-recommendations', 'workflow-descriptor', 'project-intelligence', 'project', 'project-dashboard', 'reports'].map(key => client.invalidateQueries({ queryKey: [key, projectId] })));
    const reportId = client.getQueryData<import('../projectWork/types').ProjectIntelligence>(['project-intelligence', projectId])?.reportId;
    if (reportId) await client.invalidateQueries({ queryKey: ['report-structure', reportId] });
  } });
  const best = recommendations.data?.find(t => t.recommended);
  return <section aria-label="Template intelligence" style={{ gridColumn: '1 / -1', minWidth: 0 }}>
    <h3>Template intelligence</h3>
    <p>Current template: {workflow.data?.templateName ?? 'Loading?'}</p>
    {workflow.data?.modules.length ? <p>Workflow: {workflow.data.modules.map(m => m.label).join(' ? ')}</p> : null}
    <p>Compatibility and workflow requirements are calculated by the server. These operations use no AI credits.</p>
    {recommendations.isPending ? <p>Loading recommendations?</p> : null}
    {recommendations.isError || workflow.isError ? <p role="alert">Template intelligence could not be loaded.</p> : null}
    {message ? <p role="status">{message}</p> : null}
    {preview.isError || apply.isError ? <p role="alert">{(preview.error ?? apply.error)?.message}</p> : null}
    {impact ? <div aria-label="Template impact preview">
      <h4>Template impact preview</h4>
      <p>{impact.currentTemplate} ? {impact.newTemplate}</p>
      <p>{impact.preservationMessage}</p>
      <h4>New required areas</h4><ul>{impact.newRequiredAreas.map((s,i) => <li key={i}>{s}</li>)}</ul>
      <h4>Existing content preserved</h4><ul>{impact.existingContentPreserved.map((s,i) => <li key={i}>{s}</li>)}</ul>
      <h4>Potential conflicts</h4><ul>{impact.potentialConflicts.map((s,i) => <li key={i}>{s}</li>)}</ul>
      <Button type="button" disabled={apply.isPending} onClick={() => setImpact(null)}>Cancel template change</Button>
      <Button type="button" disabled={apply.isPending} onClick={() => apply.mutate(impact.templateId)}>Apply Template</Button>
    </div> : recommendations.data?.map(t => <article key={t.templateId} style={{ border: '1px solid var(--border)', borderRadius: 8, padding: 16, marginBottom: 12, overflowWrap: 'anywhere' }}>
      <h4>{t.templateId === best?.templateId ? 'Recommended Template: ' : ''}{t.templateName}</h4>
      <p>Compatibility score: {t.compatibilityScore}/100</p>
      <ul>{t.matchingReasons.map(s => <li key={s}>{s}</li>)}</ul>
      {t.warnings.length ? <div role="note"><strong>Compatibility warning</strong><ul>{t.warnings.map(s => <li key={s}>{s}</li>)}</ul></div> : null}
      <details><summary>Missing compatibility information</summary><ul>{t.missingCompatibilityInformation.map(s => <li key={s}>{s}</li>)}</ul></details>
      <Button type="button" disabled={preview.isPending} onClick={() => preview.mutate(t.templateId)}>{t.templateId === best?.templateId ? 'Use Recommended Template' : t.warnings.length ? 'Use Anyway: Preview Impact' : 'Preview Template Change'}</Button>
    </article>)}
  </section>;
}
