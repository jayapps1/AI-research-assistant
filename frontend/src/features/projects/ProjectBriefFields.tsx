import { Field, Textarea, Select, Input, Button } from '../../components/ui';
import { CustomProjectBriefFields } from './CustomProjectBriefFields';
import type { AcademicProjectType, AcademicWorkspaceType, ProjectBrief } from '../../types/api';

type ListKey = 'targetUsers' | 'coreFeatures' | 'scopeBoundaries' | 'expectedOutputs' | 'expectedImpacts' | 'revenueStreams' | 'stakeholders';
export function ProjectBriefFields({ value, onChange, software = false, projectType, workspaceType }: { value: ProjectBrief; onChange: (v: ProjectBrief) => void; software?: boolean; projectType?: AcademicProjectType; workspaceType?: AcademicWorkspaceType }) {
  const kind = workspaceType === 'COURSEWORK' ? 'COURSEWORK' : projectType || (workspaceType === 'ACADEMIC_RESEARCH' ? 'RESEARCH_BASED_PROJECT' : software ? 'SOFTWARE_SYSTEM_DEVELOPMENT' : 'GENERAL_ACADEMIC_PROJECT');
  const engineering = kind === 'ENGINEERING_PROJECT', research = kind === 'RESEARCH_BASED_PROJECT', business = kind === 'BUSINESS_PROJECT';
  const scalarFields = [
    ['problemBeingAddressed', engineering ? 'Engineering Problem' : research ? 'Research Problem' : business ? 'Business Problem' : 'Problem Being Addressed'],
    ['proposedSolution', engineering ? 'Proposed Design / Solution' : research ? 'Proposed Study Approach' : business ? 'Proposed Product / Service' : 'Proposed Solution'],
    ['projectContext', research ? 'Study Context' : 'Project Context / Location'],
    ['expectedOutput', 'Expected Output Summary'], ['scope', 'Scope Summary'],
  ] as const;
  const lists: [ListKey, string, string][] = [
    ['targetUsers', engineering ? 'Users / Beneficiaries' : research ? 'Population / Unit of Analysis (where applicable)' : business ? 'Customer Segments / Target Market' : kind === 'SOFTWARE_SYSTEM_DEVELOPMENT' ? 'Target Users / Actors' : 'People / Beneficiaries / Participants', 'Actor'],
    ['coreFeatures', engineering ? 'Major Components / Technologies' : research ? 'Planned Research Activities' : business ? 'Value Propositions' : kind === 'SOFTWARE_SYSTEM_DEVELOPMENT' ? 'Planned Core Features' : 'Planned Activities', 'Feature'],
    ['scopeBoundaries', engineering ? 'Design Constraints' : business ? 'Operational Scope / Boundaries' : 'Scope / Boundaries', 'Scope Item'],
    ['expectedOutputs', engineering ? 'Expected Prototype / Outputs' : 'Expected Outputs', 'Expected Output'],
    ['expectedImpacts', research ? 'Expected Contributions' : 'Expected Impacts', 'Expected Impact'],
    ['stakeholders', 'Stakeholders', 'Stakeholder'],
  ];
  if (business || kind === 'SOFTWARE_SYSTEM_DEVELOPMENT') lists.push(['revenueStreams', 'Business / Revenue Model — Revenue Streams', 'Revenue Stream']);
  const recommendations: Record<string, string[]> = {
    SOFTWARE_SYSTEM_DEVELOPMENT: ['Development Approach', 'Technologies', 'Tools', 'Testing Method', 'Deployment Context'],
    ENGINEERING_PROJECT: ['Materials', 'Design Criteria', 'Standards', 'Performance Requirements', 'Testing Method'],
    RESEARCH_BASED_PROJECT: ['Research Design', 'Study Population', 'Sampling Technique', 'Data Collection Method', 'Analysis Method', 'Ethics'],
    BUSINESS_PROJECT: ['Target Market', 'Value Proposition', 'Business Revenue Model', 'Costs', 'Operational Constraints', 'Evaluation Criteria'],
    COURSEWORK: ['Assignment Focus', 'Case Context', 'Approach', 'Data Sources', 'Assessment Criteria'],
  };
  const suggested = recommendations[kind] || ['Methods', 'Resources', 'Tools', 'Data Sources', 'Constraints', 'Evaluation Criteria'];
  function rows(key: ListKey) { return value[key] || []; }
  function changeRows(key: ListKey, next: string[]) { onChange({ ...value, [key]: next }); }
  return <details className="project-brief"><summary>Project Brief — Optional · Recommended for better AI generation</summary>
    <p className="muted">Add more details to help Skilite understand your project and generate more accurate academic content. Saved details apply to future generation. Activities, components and expected outputs describe planned scope; actual implementation and testing require evidence.</p>
    <div style={{ display: 'grid', gap: 16, width: '100%' }}>
      {kind === 'SOFTWARE_SYSTEM_DEVELOPMENT' && <Field label="Development Type"><Select aria-label="Development Type" value={value.developmentType || ''} onChange={e => onChange({ ...value, developmentType: (e.target.value || undefined) as ProjectBrief['developmentType'] })}>
        <option value="">Select development type</option>
        {['WEB_APPLICATION', 'MOBILE_APPLICATION', 'DESKTOP_APPLICATION', 'API_BACKEND', 'AI_ML_SYSTEM', 'IOT_SYSTEM', 'NETWORK_SECURITY_SYSTEM', 'OTHER'].map(t => <option key={t} value={t}>{t.replaceAll('_', ' ')}</option>)}
      </Select></Field>}
      {scalarFields.map(([key, label]) => <Field key={key} label={label}><Textarea aria-label={label} rows={3} maxLength={5000} style={{ width: '100%', minHeight: 88 }} value={value[key] || ''} onChange={e => onChange({ ...value, [key]: e.target.value })} /></Field>)}
      {lists.map(([key, label, itemName]) => <fieldset key={key} style={{ minWidth: 0, margin: 0, padding: 12 }}><legend>{label}</legend>
        {rows(key).map((item, index) => <div key={index} style={{ display: 'flex', gap: 8, marginBottom: 8 }}>
          <Input aria-label={`${itemName} ${index + 1}`} maxLength={1000} style={{ flex: 1, minWidth: 0 }} value={item} onChange={e => changeRows(key, rows(key).map((row, i) => i === index ? e.target.value : row))} />
          <Button type="button" variant="secondary" aria-label={`Remove ${itemName} ${index + 1}`} onClick={() => changeRows(key, rows(key).filter((_, i) => i !== index))}>×</Button>
        </div>)}
        <Button type="button" variant="secondary" disabled={rows(key).length >= 50} onClick={() => changeRows(key, [...rows(key), ''])}>+ Add {itemName}</Button>
      </fieldset>)}
      <div><h3>Suggested Additional Details</h3><p className="muted">Optional helpers for this type of work. You can always add any field title of your own.</p><div className="toolbar" style={{ flexWrap: 'wrap' }}>{suggested.map(label => <Button key={label} type="button" variant="secondary" disabled={(value.customDetails?.length || 0) >= 40 || value.customDetails?.some(d => d.label.toLowerCase() === label.toLowerCase())} onClick={() => onChange({ ...value, customDetails: [...(value.customDetails || []), { fieldKey: crypto.randomUUID(), label, value: '' }] })}>+ {label}</Button>)}</div></div>
      <CustomProjectBriefFields value={value} onChange={onChange} />
    </div>
  </details>;
}
