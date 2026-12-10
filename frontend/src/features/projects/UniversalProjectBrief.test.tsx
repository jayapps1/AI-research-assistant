import { useState } from 'react';
import { afterEach, expect, it } from 'vitest';
import { cleanup, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ProjectBriefFields } from './ProjectBriefFields';
import type { AcademicProjectType, AcademicWorkspaceType, ProjectBrief } from '../../types/api';
afterEach(cleanup);
function Editor({ workspace, type }: { workspace: AcademicWorkspaceType; type?: AcademicProjectType }) {
  const [value, setValue] = useState<ProjectBrief>({});
  return <><ProjectBriefFields workspaceType={workspace} projectType={type} value={value} onChange={setValue} /><output aria-label="Saved facts">{JSON.stringify(value)}</output></>;
}
it.each([
  ['ACADEMIC_PROJECT', 'SOFTWARE_SYSTEM_DEVELOPMENT', 'Technologies'],
  ['ACADEMIC_RESEARCH', undefined, 'Sampling Technique'],
  ['ACADEMIC_PROJECT', 'ENGINEERING_PROJECT', 'Materials'],
  ['ACADEMIC_PROJECT', 'BUSINESS_PROJECT', 'Costs'],
  ['COURSEWORK', undefined, 'Case Context'],
  ['ACADEMIC_PROJECT', 'OTHER', 'Resources'],
] as [AcademicWorkspaceType, AcademicProjectType | undefined, string][])('offers optional relevant suggestions and arbitrary fields for %s / %s', async (workspace, type, suggestion) => {
  render(<Editor workspace={workspace} type={type} />);
  await userEvent.click(screen.getByText(/Project Brief.*Optional/));
  await userEvent.click(screen.getByRole('button', { name: `+ ${suggestion}` }));
  expect(screen.getByLabelText('Field Title 1')).toHaveValue(suggestion);
  expect(screen.getByLabelText('Field Value 1')).toHaveValue('');
  await userEvent.click(screen.getByRole('button', { name: '+ Add Field' }));
  await userEvent.type(screen.getByLabelText('Field Title 2'), 'Unanticipated Field');
  await userEvent.type(screen.getByLabelText('Field Value 2'), 'User-defined decision');
  expect(JSON.parse(screen.getByLabelText('Saved facts').textContent!).customDetails[1]).toMatchObject({ label: 'Unanticipated Field', value: 'User-defined decision' });
  if (workspace === 'COURSEWORK') {
    expect(screen.queryByRole('button', { name: '+ Sampling Technique' })).not.toBeInTheDocument();
    expect(screen.queryByLabelText('Development Type')).not.toBeInTheDocument();
  }
  for (const advanced of ['Field Type', 'Status', 'Category', 'Move Up', 'Move Down']) expect(screen.queryByText(advanced)).not.toBeInTheDocument();
});
