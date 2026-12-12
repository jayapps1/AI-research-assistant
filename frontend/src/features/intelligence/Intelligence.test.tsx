import { render, screen, fireEvent, cleanup } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { ProjectReadiness, ProjectTraceability } from './ProjectReadiness';
import { ObjectiveAnalysis } from './ObjectiveAnalysis';
import { intelligenceApi } from './api';
import { analysisApi } from '../../api/endpoints';
vi.mock('./api', () => ({ intelligenceApi: { analysis: vi.fn(), readiness: vi.fn(), traceability: vi.fn() } }));
vi.mock('../../api/endpoints', () => ({ analysisApi: { createRun: vi.fn() } }));
afterEach(cleanup);
beforeEach(() => vi.resetAllMocks());
function show(child: React.ReactNode) { const client = new QueryClient({ defaultOptions: { queries: { retry: false } } }); return render(<MemoryRouter><QueryClientProvider client={client}>{child}</QueryClientProvider></MemoryRouter>); }
it('shows backend readiness, explanations, category expansion and deterministic next links', async () => {
 vi.mocked(intelligenceApi.readiness).mockResolvedValue({ projectId: 'p', overallReadiness: 25, reportReadiness: 0, categories: [{ key: 'TESTING', label: 'Testing', percent: 25, required: true, requiredItems: 4, completedItems: 1, missingItems: ['Actual results missing'], warnings: [] }], issues: [], blockingIssueCount: 0, warningCount: 1, readyForFinalization: false, nextActions: [{ id: 'test', code: 'TEST_RESULT_MISSING', priority: 'HIGH', title: 'Record actual results', description: '3 results missing', category: 'TESTING', targetRoute: '/app/projects/p/research?module=TESTING', actionType: 'NAVIGATE' }], calculation: 'Equal weight per required atomic check', sections: [] });
 show(<ProjectReadiness projectId="p" />);expect(await screen.findByText('25% / Report: 0%')).toBeInTheDocument();fireEvent.click(screen.getByText('Testing ? 25% (required)'));expect(screen.getByText('1 of 4 declared checks complete.')).toBeInTheDocument();expect(screen.getByRole('link', { name: 'Record actual results' })).toHaveAttribute('href', '/app/projects/p/research?module=TESTING');expect(analysisApi.createRun).not.toHaveBeenCalled();
});
it('shows objective empty state and retains advanced analysis deep link for software', async () => {
 vi.mocked(intelligenceApi.analysis).mockResolvedValue({ projectId: 'p', projectType: 'SOFTWARE_SYSTEM_DEVELOPMENT', objectives: [{ objectiveId: 'o', objective: 'Evaluate usability', status: 'NOT_STARTED', runs: [], datasets: [], targetRoute: '/analysis?objectiveId=o' }], datasets: [], capabilities: ['USABILITY'], warnings: [] });
 show(<ObjectiveAnalysis projectId="p" />);expect(await screen.findByText('Evaluate usability')).toBeInTheDocument();expect(screen.getByText(/No dataset has been linked/)).toBeInTheDocument();expect(screen.getByRole('button', { name: 'Create objective analysis plan' })).toBeDisabled();expect(screen.getByRole('link', { name: 'Advanced Analysis' })).toHaveAttribute('href', '/app/projects/p/analysis?objectiveId=o&datasetId=&view=advanced');
});
it('shows traceability chain and actionable warning', async () => {
 vi.mocked(intelligenceApi.traceability).mockResolvedValue({ projectId: 'p', rows: [{ objectiveId: 'o', objective: 'Research objective', entities: [{ type: 'ANALYSIS_RUN', id: 'r', label: 'Completed survey analysis', status: 'COMPLETED' }], warnings: ['Conclusion does not yet address this objective.'] }], unlinkedEntities: [] });
 show(<ProjectTraceability projectId="p" />);expect(await screen.findByText('Research objective')).toBeInTheDocument();expect(screen.getByText('Conclusion does not yet address this objective.')).toBeInTheDocument();expect(screen.getByRole('link', { name: 'Open objective analysis' })).toHaveAttribute('href', '/app/projects/p/analysis?objectiveId=o');
});
it('shows loading and structured unavailability', async () => {
 vi.mocked(intelligenceApi.readiness).mockRejectedValue(new Error('READINESS_UNAVAILABLE'));
 show(<ProjectReadiness projectId="p" />);expect(screen.getByText('Loading project readiness...')).toBeInTheDocument();expect(await screen.findByRole('alert')).toHaveTextContent('Readiness unavailable');
});
