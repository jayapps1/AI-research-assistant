import { useState } from 'react';
import { cleanup, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, expect, it, vi } from 'vitest';
import { ProjectBriefFields } from './ProjectBriefFields';
import { NestedSectionTree } from './NestedSectionTree';
import type { ProjectBrief, SectionStructureResponse, AcademicProjectType } from '../../types/api';

afterEach(cleanup);
function Editor({ kind = 'SOFTWARE_SYSTEM_DEVELOPMENT', initial = {} }: { kind?: AcademicProjectType; initial?: ProjectBrief }) {
  const [brief, setBrief] = useState(initial);
  return <><ProjectBriefFields projectType={kind} value={brief} onChange={setBrief} /><output aria-label="Saved brief">{JSON.stringify(brief)}</output></>;
}
it('starts collapsed and supports ordered arrays, removal and custom details', async () => {
  render(<Editor />); const user=userEvent.setup();
  const summary=screen.getByText(/Project Brief.*Optional/);
  expect(summary.closest('details')).not.toHaveAttribute('open'); await user.click(summary);
  const enter = async (label: string, text: string) => {
    await user.click(screen.getByLabelText(label));
    await user.paste(text);
  };
  await user.selectOptions(screen.getByLabelText('Development Type'),'WEB_APPLICATION');
  await user.selectOptions(screen.getByLabelText('Development Type'),'');
  expect(JSON.parse(screen.getByLabelText('Saved brief').textContent!).developmentType).toBeUndefined();

  for(const [name,value] of [['Actor','Farmer'],['Feature','Ordering'],['Scope Item','Ghana'],['Expected Output','Web application']]) {
    await user.click(screen.getByRole('button',{name:`+ Add ${name}`})); await enter(`${name} 1`,value);
  }
  await user.click(screen.getByRole('button',{name:'+ Add Actor'})); await enter('Actor 2','Buyer');
  await user.click(screen.getByLabelText('Remove Actor 1'));
  await user.click(screen.getByRole('button',{name:'+ Add Field'}));
  await enter('Field Title 1','Deployment Context');
  await enter('Field Value 1','District agricultural offices');
  const brief=JSON.parse(screen.getByLabelText('Saved brief').textContent!);
  expect(brief.targetUsers).toEqual(['Buyer']); expect(brief.coreFeatures).toEqual(['Ordering']);
  expect(brief.scopeBoundaries).toEqual(['Ghana']); expect(brief.expectedOutputs).toEqual(['Web application']);
  expect(brief.customDetails).toEqual([expect.objectContaining({label:'Deployment Context',value:'District agricultural offices',values:['District agricultural offices'],type:'LONG_TEXT',fieldKey:expect.any(String)})]);
  for(const name of ['Feature','Scope Item','Expected Output']) await user.click(screen.getByLabelText(`Remove ${name} 1`));
  await user.click(screen.getByLabelText('Remove field 1'));
  expect(JSON.parse(screen.getByLabelText('Saved brief').textContent!).customDetails).toEqual([]);
});
it.each(['ENGINEERING_PROJECT','RESEARCH_BASED_PROJECT','BUSINESS_PROJECT','GENERAL_ACADEMIC_PROJECT','OTHER'] as AcademicProjectType[])('uses relevant fields for %s', async kind => {
  render(<Editor kind={kind} />); await userEvent.click(screen.getByText(/Project Brief.*Optional/));
  expect(screen.queryByLabelText('Development Type')).not.toBeInTheDocument();
  if(kind==='ENGINEERING_PROJECT')expect(screen.getByLabelText('Engineering Problem')).toBeInTheDocument();
  if(kind==='BUSINESS_PROJECT')expect(screen.getByLabelText('Business Problem')).toBeInTheDocument();
  if(kind==='RESEARCH_BASED_PROJECT')expect(screen.getByLabelText('Research Problem')).toBeInTheDocument();
});
it('reloads and edits existing brief values in the shared settings editor', async () => {
  render(<Editor initial={{targetUsers:['Farmer','Buyer']}} />); await userEvent.click(screen.getByText(/Project Brief.*Optional/));
  expect(screen.getByLabelText('Actor 1')).toHaveValue('Farmer');
  await userEvent.click(screen.getByRole('button',{name:'+ Add Actor'})); await userEvent.type(screen.getByLabelText('Actor 3'),'Logistics Provider');
  expect(JSON.parse(screen.getByLabelText('Saved brief').textContent!).targetUsers).toEqual(['Farmer','Buyer','Logistics Provider']);
});
it('supports arbitrary simple fields, long values, title/value edits and removal without schema controls', async () => {
  render(<Editor kind="RESEARCH_BASED_PROJECT" />); const user = userEvent.setup();
  await user.click(screen.getByText(/Project Brief.*Optional/));
  expect(screen.getByText('Add any extra information you want Skilite to understand about this project.')).toBeInTheDocument();
  await user.click(screen.getByRole('button', { name: '+ Add Field' }));
  await user.click(screen.getByLabelText('Field Title 1')); await user.paste('Fire Appliance Type');
  await user.click(screen.getByLabelText('Field Value 1')); await user.paste('Water Tender');
  const key = JSON.parse(screen.getByLabelText('Saved brief').textContent!).customDetails[0].fieldKey;
  await user.click(screen.getByRole('button', { name: '+ Add Field' }));
  await user.click(screen.getByLabelText('Field Title 2')); await user.paste('Data Collection Method');
  const longValue = 'Questionnaires and semi-structured interviews with selected farmers and buyers. '.repeat(8);
  await user.click(screen.getByLabelText('Field Value 2')); await user.paste(longValue);
  await user.clear(screen.getByLabelText('Field Title 1')); await user.click(screen.getByLabelText('Field Title 1')); await user.paste('Emergency Vehicle');
  await user.clear(screen.getByLabelText('Field Value 1')); await user.click(screen.getByLabelText('Field Value 1')); await user.paste('Rescue Tender');
  const fields = JSON.parse(screen.getByLabelText('Saved brief').textContent!).customDetails;
  expect(fields[0]).toMatchObject({ fieldKey: key, label: 'Emergency Vehicle', value: 'Rescue Tender' });
  expect(fields[1].value).toBe(longValue);
  for (const label of ['Field Type', 'Category', 'Status', 'Move Up', 'Move Down']) expect(screen.queryByText(label)).not.toBeInTheDocument();
  expect(screen.queryByRole('button', { name: /Move up|Move down|Delete Field/ })).not.toBeInTheDocument();
  expect(screen.getByLabelText('Field Value 2').tagName).toBe('TEXTAREA');
  expect(screen.getByLabelText('Field Value 2').closest('.project-detail-row')).toBeInTheDocument();
  await user.click(screen.getByLabelText('Remove field 1'));
  expect(JSON.parse(screen.getByLabelText('Saved brief').textContent!).customDetails).toHaveLength(1);
});
it('preserves legacy values and hidden metadata on reload and title edits, and permits free text edits', async () => {
  render(<Editor initial={{ customDetails: [
    { fieldKey: 'languages', label: 'Languages', value: 'Java', values: ['Java', 'Python'], type: 'MULTI_VALUE', category: 'TECHNOLOGY', status: 'PREFERRED', options: ['Java', 'Python', 'R'] },
    { fieldKey: 'population', label: 'Population Size', value: '120', values: ['120'], type: 'NUMBER', category: 'METHOD', status: 'CONFIRMED' },
  ] }} />); const user = userEvent.setup();
  await user.click(screen.getByText(/Project Brief.*Optional/));
  expect(screen.getByLabelText('Field Value 1')).toHaveValue('Java\nPython');
  await user.clear(screen.getByLabelText('Field Title 1')); await user.click(screen.getByLabelText('Field Title 1')); await user.paste('Programming Languages');
  let fields = JSON.parse(screen.getByLabelText('Saved brief').textContent!).customDetails;
  expect(fields[0]).toMatchObject({ fieldKey: 'languages', type: 'MULTI_VALUE', category: 'TECHNOLOGY', status: 'PREFERRED', values: ['Java', 'Python'], options: ['Java', 'Python', 'R'] });
  await user.clear(screen.getByLabelText('Field Value 2')); await user.click(screen.getByLabelText('Field Value 2')); await user.paste('Approximately 120 participants');
  fields = JSON.parse(screen.getByLabelText('Saved brief').textContent!).customDetails;
  expect(fields[1]).toMatchObject({ fieldKey: 'population', type: 'LONG_TEXT', value: 'Approximately 120 participants', status: 'CONFIRMED', category: 'METHOD' });
});
it('warns about duplicate titles while allowing distinct database titles and flags contradictory context', async () => {
  render(<Editor initial={{ projectContext: 'Ghana', customDetails: [{ label: 'Location', value: 'Kenya' }, { label: 'Primary Database', value: 'PostgreSQL' }, { label: 'Analytics Database', value: 'ClickHouse' }] }} />);
  await userEvent.click(screen.getByText(/Project Brief.*Optional/));
  expect(screen.getByRole('alert')).toHaveTextContent('Ghana / Kenya');
  expect(screen.queryByText(/Each field title must be distinct/)).not.toBeInTheDocument();
  await userEvent.clear(screen.getByLabelText('Field Title 3'));
  await userEvent.click(screen.getByLabelText('Field Title 3')); await userEvent.paste('Primary Database');
  expect(screen.getByText(/Each field title must be distinct/)).toBeInTheDocument();
});
it('keeps zero additional fields optional', async () => {
  render(<Editor />); await userEvent.click(screen.getByText(/Project Brief.*Optional/));
  expect(screen.queryByLabelText('Field Title 1')).not.toBeInTheDocument();
  expect(screen.queryByRole('alert')).not.toBeInTheDocument();
});
it('selects exact nodes at arbitrary depth and supports adding a descendant', async () => {
  const deep={id:'deep',heading:'Backend Architecture',sectionNumber:'I.B.3',subsections:[]} as unknown as SectionStructureResponse;
  const child={id:'child',heading:'Architecture',subsections:[deep]} as unknown as SectionStructureResponse;
  const root={id:'root',heading:'Design',subsections:[child]} as unknown as SectionStructureResponse;
  const select=vi.fn(),add=vi.fn();
  render(<NestedSectionTree nodes={[root]} parentId="parent" selectedId="deep" disabled={false} onSelect={select} onAdd={add} onRename={vi.fn()} onDelete={vi.fn()} onMove={vi.fn()} onReorder={vi.fn()} />);
  const target=screen.getByRole('button',{name:'I.B.3 Backend Architecture'});
  expect(target).toHaveAttribute('aria-current','true'); await userEvent.click(target); expect(select).toHaveBeenCalledWith(deep);
  await userEvent.click(screen.getByLabelText('Add subsection to Backend Architecture')); expect(add).toHaveBeenCalledWith(deep);
});
