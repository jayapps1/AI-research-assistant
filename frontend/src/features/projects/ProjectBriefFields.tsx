import { Field, Textarea, Select } from '../../components/ui';
import type { ProjectBrief } from '../../types/api';

export function ProjectBriefFields({ value, onChange, software }: { value: ProjectBrief; onChange: (v: ProjectBrief) => void; software: boolean }) {
  const fields = [
    ['problemBeingAddressed', 'Problem Being Addressed'], ['proposedSolution', 'Proposed Solution'],
    ['targetUsers', 'Target Users / Actors (one per line)'], ['coreFeatures', 'Planned Core Features (one per line)'],
    ['scope', 'Scope / Boundaries'], ['projectContext', 'Project Context / Location'], ['expectedOutput', 'Expected Output'],
  ] as const;
  return <details><summary>Project Brief (optional)</summary>
    <p className="muted">Saved project understanding for future generations. Features describe planned scope; record actual implementation and test evidence separately.</p>
    {software && <Field label="What are you developing?">
      <Select value={value.developmentType || ''} onChange={e => onChange({ ...value, developmentType: e.target.value as ProjectBrief['developmentType'] })}>
        <option value="">Select development type</option>
        {['WEB_APPLICATION', 'MOBILE_APPLICATION', 'DESKTOP_APPLICATION', 'API_BACKEND', 'AI_ML_SYSTEM', 'IOT_SYSTEM', 'NETWORK_SECURITY_SYSTEM', 'OTHER'].map(t => <option key={t} value={t}>{t.replaceAll('_', ' ')}</option>)}
      </Select>
    </Field>}
    {fields.map(([key, label]) => <Field key={key} label={label}><Textarea rows={2} maxLength={5000} value={value[key] || ''} onChange={e => onChange({ ...value, [key]: e.target.value })} /></Field>)}
  </details>;
}
