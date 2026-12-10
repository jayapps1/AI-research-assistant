import { useState } from 'react';
import { afterEach, expect, it, vi } from 'vitest';
import { cleanup, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { TemporaryGenerationInstructions } from './TemporaryGenerationInstructions';
import { GeneratedSectionPreview } from './GeneratedSectionPreview';
vi.mock('../../components/editor/ReportRichEditor', () => ({ ReportRichEditor: ({ contentJson, readOnly }: { contentJson: string; readOnly: boolean }) => <div data-testid="structured-preview" data-read-only={readOnly}>{contentJson}</div> }));
afterEach(cleanup);
const commands=['image','table','chart'].map((name,index)=>({command:`/${name}`,aliases:[],label:name,description:`Create ${name}`,artifactType:name.toUpperCase(),executionType:name.toUpperCase(),argumentPolicy:name==='chart'?'NUMERIC_DATA_OR_DATASET':'PROJECT_CONTEXT',displayOrder:index,primaryVisible:true,available:true,executionSupported:true}));
function Instructions() { const [value, setValue] = useState('');return <TemporaryGenerationInstructions commands={commands} value={value} onChange={setValue} />; }
it.each(['/image', '/table', '/chart'])('inserts the %s command with its description', async command => {
  render(<Instructions />);await userEvent.click(screen.getByRole('button', { name: command }));
  expect(screen.getByLabelText('Temporary generation instructions')).toHaveValue(`${command}`);
});
it('offers slash suggestions and preserves ordinary text separately', async () => {
  render(<Instructions />);await userEvent.type(screen.getByLabelText('Temporary generation instructions'), 'Keep this concise.\n/');
  expect(screen.getByRole('listbox', { name: 'Slash command suggestions' })).toBeInTheDocument();
  await userEvent.click(screen.getByRole('option', { name: /\/table/ }));
  expect(screen.getByLabelText('Temporary generation instructions')).toHaveValue('Keep this concise.\n/table');
  expect(screen.queryByRole('listbox')).not.toBeInTheDocument();
});
it('keeps existing instructions on a separate line when a chip inserts at the beginning', async () => {
  render(<Instructions />);const input=screen.getByLabelText('Temporary generation instructions') as HTMLTextAreaElement;
  await userEvent.type(input,'Keep this concise.');input.setSelectionRange(0,0);
  await userEvent.click(screen.getByRole('button',{name:'/table'}));
  expect(input).toHaveValue('/table\nKeep this concise.');
});
it('renders canonical artifact JSON and retains successful output with a chart error', async () => {
  const contentJson = JSON.stringify({ type: 'doc', content: [{ type: 'table', content: [] }, { type: 'figure', attrs: { caption: 'Proposed process' } }] });
  render(<GeneratedSectionPreview label="Artifact preview" draft={{ draftText: 'Proposed prose', draftContentJson: contentJson, sourceIds: [], safetyPolicy: 'PREVIEW', citations: [], savedAt: '', artifacts: [
    { id: 'table', type: 'TABLE', instruction: 'Compare supplied methods', status: 'READY' },
    { id: 'chart', type: 'CHART', instruction: 'Participant responses', status: 'FAILED', code: 'CHART_DATA_REQUIRED', message: 'No suitable numeric data is available for this chart.' },
  ] }} />);
  expect(await screen.findByTestId('structured-preview')).toHaveTextContent(contentJson);
  expect(screen.getByTestId('structured-preview')).toHaveAttribute('data-read-only', 'true');
  expect(screen.getByRole('status')).toHaveTextContent('TABLE: Ready');
  expect(screen.getByRole('alert')).toHaveTextContent('CHART_DATA_REQUIRED');
});
