import { render, screen, fireEvent, cleanup, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { ProjectCopilot } from './ProjectCopilot';
import { ReportSectionContextPanel } from './ReportSectionContextPanel';
import { copilotApi } from './api';
import type { CopilotContext } from './types';
import { selectionFromRoute } from './context';
vi.mock('./api', () => ({ copilotApi: { context: vi.fn(), ask: vi.fn() } }));
afterEach(cleanup);
function fixture(projectId = 'project-a'): CopilotContext { return {
 project: { projectId, workspaceId: 'workspace-a', title: projectId, workspaceType: 'ACADEMIC_PROJECT', projectType: 'SOFTWARE_SYSTEM_DEVELOPMENT', templateId: null, templateName: 'Software template' }, selection: { area: 'PROJECT_WORK', moduleKey: 'SYSTEM_DESIGN' }, contextLabel: 'System Design', objective: null,
 facts: [{ label: 'Architecture', value: 'Saved layered architecture decision', provenance: 'USER_DECISION' }], requirements: [], workRecords: [], testing: { defined: 3, executed: 1, passed: 1, failed: 0, notExecuted: 2, withEvidence: 1 }, datasets: [], empiricalResults: [], evidence: [], reportDestinations: [], templateRequirements: [], sectionReadiness: { sectionId: 'section-a', heading: 'System Design', status: 'NOT_READY', prerequisites: ['Diagram missing'], targetRoute: '/report?sectionId=section-a' }, projectReadiness: 20, reportReadiness: 10, nextBestActions: [{ id: 'test', code: 'TEST_RESULT_MISSING', priority: 'HIGH', title: 'Record test results', description: '2 missing', category: 'TESTING', targetRoute: '/app/projects/project-a/research?module=TESTING', actionType: 'NAVIGATE' }], availableDocuments: [{ id: 'doc-a', title: 'Verified source' }], generationCapabilities: null,
 actions: [{ type: 'ASK', label: 'Ask about this context', available: true, unavailableReason: null, targetRoute: null, providerBacked: true }, { type: 'EXPLAIN_RESULTS', label: 'Explain saved results', available: false, unavailableReason: 'No completed analysis', targetRoute: null, providerBacked: true }, { type: 'OPEN_STUDIO', label: 'Open AI Studio', available: true, unavailableReason: null, targetRoute: '/app/projects/project-a/assistant', providerBacked: false }], warnings: [], sourcesChangedSinceSectionSave: false,
}; }
function show(node = <ProjectCopilot projectId="project-a" />, route = '/app/projects/project-a/research?module=SYSTEM_DESIGN') {
 const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
 return render(<MemoryRouter initialEntries={[route]}><QueryClientProvider client={client}>{node}</QueryClientProvider></MemoryRouter>);
}
beforeEach(() => { vi.resetAllMocks(); vi.mocked(copilotApi.context).mockImplementation(async id => fixture(id)); });
it('opens contextual drawer, displays verified context, closes on Escape and preserves input', async () => {
 show(); fireEvent.click(screen.getByRole('button', { name: 'Open AI Copilot' }));
 const dialog = await screen.findByRole('dialog', { name: 'AI Copilot' }); expect(await screen.findByText('Working with: System Design')).toBeInTheDocument();
 fireEvent.change(screen.getByLabelText('Your question'), { target: { value: 'Review my architecture' } });
 expect(screen.getByRole('button', { name: 'Explain saved results' })).toBeDisabled();
 expect(screen.getByRole('link', { name: 'Open AI Studio' })).toHaveAttribute('href', '/app/projects/project-a/assistant');
 fireEvent.keyDown(dialog, { key: 'Escape' }); await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
 fireEvent.click(screen.getByRole('button', { name: 'Open AI Copilot' })); expect(await screen.findByLabelText('Your question')).toHaveValue('Review my architecture');
 expect(copilotApi.ask).not.toHaveBeenCalled();
});
it('uses scoped source selection and existing conversation response without saving a report', async () => {
 vi.mocked(copilotApi.ask).mockResolvedValue({ conversationId: 'conversation-a', queryId: 'query-a', answer: 'Supported answer', citations: [] });
 show(); fireEvent.click(screen.getByRole('button', { name: 'Open AI Copilot' })); await screen.findByLabelText('Your question');
 fireEvent.click(screen.getByLabelText('Include literature sources')); await screen.findByLabelText('Source scope');
 fireEvent.change(screen.getByLabelText('Source scope'), { target: { value: 'SELECTED_DOCUMENTS' } });
 const select = await screen.findByLabelText('Selected source documents');
 fireEvent.change(select, { target: { value: 'doc-a' } });
 const question = await screen.findByLabelText('Your question'); fireEvent.change(question, { target: { value: 'Review this decision' } });
 fireEvent.click(screen.getByRole('button', { name: 'Ask about this context' }));
 expect(await screen.findByText('Supported answer')).toBeInTheDocument();
 expect(copilotApi.ask).toHaveBeenCalledWith('project-a', expect.objectContaining({ context: expect.objectContaining({ moduleKey: 'SYSTEM_DESIGN', includeSources: true, sourceScope: 'SELECTED_DOCUMENTS', documentIds: ['doc-a'] }) }));
});
it('does not expose the previous project answer or prompt after project switching', async () => {
 const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
 const wrapper = (id: string) => <MemoryRouter><QueryClientProvider client={client}><ProjectCopilot projectId={id} /></QueryClientProvider></MemoryRouter>;
 const view = render(wrapper('project-a')); fireEvent.click(screen.getByRole('button', { name: 'Open AI Copilot' }));
 fireEvent.change(await screen.findByLabelText('Your question'), { target: { value: 'Private project A prompt' } });
 view.rerender(wrapper('project-b')); expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
 fireEvent.click(screen.getByRole('button', { name: 'Open AI Copilot' })); expect(await screen.findByLabelText('Your question')).toHaveValue(''); expect(screen.queryByText('project-a')).not.toBeInTheDocument();
});
it('retains the prompt on recoverable provider errors', async () => {
 vi.mocked(copilotApi.ask).mockRejectedValue(new Error('AI_PROVIDER_UNAVAILABLE'));
 show(); fireEvent.click(screen.getByRole('button', { name: 'Open AI Copilot' })); fireEvent.change(await screen.findByLabelText('Your question'), { target: { value: 'Keep this request' } }); fireEvent.click(screen.getByRole('button', { name: 'Ask about this context' }));
 await screen.findByText('Copilot request failed; your question and selection are preserved'); expect(screen.getByLabelText('Your question')).toHaveValue('Keep this request');
});
it('shows section prerequisites and opens the existing section drafting workflow', async () => {
 const draft = vi.fn(); show(<ReportSectionContextPanel projectId="project-a" reportId="report-a" chapterId="chapter-a" sectionId="section-a" onDraft={draft} />);
 expect(await screen.findByText('Project sources ? NOT READY')).toBeInTheDocument(); fireEvent.click(screen.getByText('Project sources ? NOT READY')); expect(screen.getByText('Diagram missing')).toBeInTheDocument(); fireEvent.click(screen.getByRole('button', { name: 'Open section draft assistant' })); expect(draft).toHaveBeenCalledOnce();
});
it('derives analysis and report deep-link context without treating AI Studio as a stage', () => {
 expect(selectionFromRoute('/app/projects/a/analysis', '?objectiveId=o&datasetId=d&analysisRunId=r')).toEqual({ area: 'ANALYSIS', objectiveId: 'o', datasetId: 'd', analysisRunId: 'r' });
 expect(selectionFromRoute('/app/projects/a/report', '?reportId=r&chapterId=c&sectionId=s')).toEqual({ area: 'REPORT', reportId: 'r', chapterId: 'c', sectionId: 's' });
});
