import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { expect, it, vi } from 'vitest';
import { ObjectiveAnalysis } from './ObjectiveAnalysis';
import { api } from '../../api/client';
import { analysisApi } from '../../api/endpoints';

vi.mock('../../api/endpoints', () => ({ analysisApi: { createRun: vi.fn().mockResolvedValue({ id: 'run' }), createFinding: vi.fn().mockResolvedValue({}) }, datasetApi: { variables: vi.fn().mockResolvedValue([{id:'score',variableName:'Score',measurementLevel:'RATIO'}, {id:'group',variableName:'Group',measurementLevel:'NOMINAL'}]) } }));
vi.mock('../../api/client', () => ({ api: { post: vi.fn().mockImplementation((url: string) => Promise.resolve({ data: url.includes('recommendation') ? { recommendedMethod:'T_TEST',rationale:'Two observed groups',assumptions:['Independence NOT_EVALUATED'],warnings:[],blockingIssues:[] } : {id:'result',summary:'Welch t-test',resultPayloadJson:'{"statistic":-3.674234614,"df":4,"pValue":0.0213116411}',datasetRevisionId:'revision',resultOrigin:'SYSTEM_CALCULATED'} })) } }));
vi.mock('./api', () => ({ intelligenceApi: { analysis: vi.fn().mockResolvedValue({
  projectType: 'ACADEMIC_RESEARCH', capabilities: [], warnings: [],
  datasets: [{ id: 'dataset', name: 'Survey', status: 'READY' }],
  objectives: [{ objectiveId: 'objective', objective: 'Compare groups', status: 'NOT_STARTED', datasets: [], runs: [] }],
}) } }));

it('requires an explicit method and preserves that choice when creating a plan', async () => {
  const user = userEvent.setup();
  render(<MemoryRouter><QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
    <ObjectiveAnalysis projectId="project" />
  </QueryClientProvider></MemoryRouter>);
  const create = await screen.findByRole('button', { name: 'Create objective analysis plan' });
  expect(create).toBeDisabled();
  await user.selectOptions(screen.getByLabelText('Choose dataset'), 'dataset');
  expect(create).toBeDisabled();
  await user.click(await screen.findByLabelText('Score (RATIO)'));
  await user.click(screen.getByLabelText('Group (NOMINAL)'));
  await user.click(screen.getByRole('button', { name: 'Get backend recommendation' }));
  await waitFor(() => expect(screen.getByLabelText('Statistical method')).toHaveValue('T_TEST'));
  await user.click(screen.getByRole('button', { name: 'Create objective analysis plan' }));
  await waitFor(() => expect(analysisApi.createRun).toHaveBeenCalledWith('project', expect.objectContaining({ analysisType: 'T_TEST', datasetId: 'dataset', objectiveId: 'objective' })));
  expect(api.post).toHaveBeenCalledTimes(1);
  await user.click(await screen.findByRole('button', { name: 'Execute analysis' }));
  await screen.findByText('statistic');
  expect(api.post).toHaveBeenCalledWith('/analysis-runs/run/execute');
});
