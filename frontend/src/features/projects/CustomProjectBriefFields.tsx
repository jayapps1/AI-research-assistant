import { Button, Field, Input, Textarea } from '../../components/ui';
import type { ProjectBrief, ProjectBriefCustomField } from '../../types/api';

function briefConflicts(brief: ProjectBrief): string[] {
  const normalize = (s: string) => s.toLowerCase().replace(/[^a-z0-9]/g, '');
  const aliases: Record<string, string> = { location: 'location', projectlocation: 'location', projectcontext: 'location', studyarea: 'location', studycontext: 'location', country: 'location', problembeingaddressed: 'problem', researchproblem: 'problem', proposedsolution: 'solution', projectscope: 'scope', expectedoutput: 'output', expectedoutputsummary: 'output' };
  const known = new Map<string, string>();
  for (const [key, value] of [['location', brief.projectContext], ['problem', brief.problemBeingAddressed], ['solution', brief.proposedSolution], ['scope', brief.scope], ['output', brief.expectedOutput]]) if (value?.trim()) known.set(key!, value.trim());
  const conflicts: string[] = [];
  for (const field of brief.customDetails || []) {
    const value = (field.values ?? [field.value]).map(v => v.trim()).filter(Boolean).join('; ');
    if (!value) continue;
    const key = aliases[normalize(field.label)] || normalize(field.label);
    const existing = known.get(key);
    if (existing && existing.toLowerCase() !== value.toLowerCase()) conflicts.push(`${field.label} conflicts with another project detail (${existing} / ${value}). Review both values.`);
    known.set(key, value);
  }
  return conflicts;
}

function fieldValue(field: ProjectBriefCustomField) {
  return field.values?.length ? field.values.join('\n') : field.value || '';
}

export function CustomProjectBriefFields({ value, onChange }: { value: ProjectBrief; onChange: (brief: ProjectBrief) => void }) {
  const fields = value.customDetails || [];
  const update = (index: number, changes: Partial<ProjectBriefCustomField>) => onChange({ ...value, customDetails: fields.map((field, i) => i === index ? { ...field, ...changes } : field) });
  const conflicts = briefConflicts(value);
  const duplicateTitles = fields.filter((field, index) => field.label.trim() && fields.some((other, i) => i < index && other.label.trim().toLowerCase() === field.label.trim().toLowerCase()));
  return <fieldset className="additional-project-details"><legend>Additional Project Details</legend>
    <p className="muted">Add any extra information you want Skilite to understand about this project.</p>
    {fields.map((field, index) => <div key={field.fieldKey || index} className="project-detail-row">
      <Field label="Field Title"><Input required aria-label={`Field Title ${index + 1}`} maxLength={120} placeholder="e.g. Study Area" value={field.label} onChange={e => update(index, { label: e.target.value })} /></Field>
      <Field label="Field Value"><Textarea aria-label={`Field Value ${index + 1}`} rows={2} maxLength={field.type === 'MULTI_VALUE' ? undefined : 5000} value={fieldValue(field)} onChange={e => {
        // Keep untouched legacy metadata and values. A legacy list stays a list internally;
        // editing another typed value adopts free text so invisible type rules cannot block edits.
        const values = field.type === 'MULTI_VALUE' ? e.target.value.split('\n') : [e.target.value];
        update(index, { type: field.type === 'MULTI_VALUE' ? field.type : 'LONG_TEXT', values, value: values[0] || '' });
      }} /></Field>
      <Button type="button" variant="secondary" className="project-detail-remove" aria-label={`Remove field ${index + 1}`} onClick={() => onChange({ ...value, customDetails: fields.filter((_, i) => i !== index) })}>Remove</Button>
    </div>)}
    <Button type="button" variant="secondary" disabled={fields.length >= 40} onClick={() => onChange({ ...value, customDetails: [...fields, { fieldKey: crypto.randomUUID(), label: '', value: '' }] })}>+ Add Field</Button>
    {duplicateTitles.length > 0 && <p role="alert">Each field title must be distinct. Remove accidental duplicates or use titles such as Primary Database and Analytics Database.</p>}
    {conflicts.length > 0 && <div role="alert"><strong>Project details need review</strong>{conflicts.map(conflict => <p key={conflict}>{conflict}</p>)}<p>You can save this draft. Resolve the conflicting values before AI generation.</p></div>}
    {fields.some(field => fieldValue(field).trim()) && <details><summary>Project Context Summary</summary><dl>{fields.filter(field => fieldValue(field).trim()).map((field, index) => <div key={field.fieldKey || index}><dt>{field.label}</dt><dd style={{ whiteSpace: 'pre-wrap' }}>{fieldValue(field)}</dd></div>)}</dl></details>}
  </fieldset>;
}
