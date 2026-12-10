import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, cleanup } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { api } from '../../api/client';
import { documentApi } from '../../api/endpoints';
import { ProjectGapReview } from './ProjectGapReview';
vi.mock('../../api/client', () => ({ api: { get: vi.fn(), post: vi.fn(), patch: vi.fn() } }));
vi.mock('../../api/endpoints', () => ({ documentApi: { list: vi.fn() } }));
const gap = { projectId: 'p1', text: 'Within the reviewed sources, workflow coverage is limited.', status: 'PROVISIONAL', confidence: 'LOW', reason: 'Limited evidence coverage', revision: 1 };
let client: QueryClient;
beforeEach(() => { vi.resetAllMocks(); client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } }); vi.mocked(api.get).mockResolvedValue({ data: gap }); vi.mocked(api.post).mockResolvedValue({ data: gap }); vi.mocked(api.patch).mockResolvedValue({ data: gap }); });
afterEach(() => { cleanup(); client.clear(); });
function mount() { render(<QueryClientProvider client={client}><ProjectGapReview projectId="p1" reportId="r1" /></QueryClientProvider>); }
it('supports review, editing and acceptance without another generation call', async () => {
  mount(); const user = userEvent.setup(); await user.click(screen.getByText('Review / Discover Research Gap'));
  const edit = await screen.findByLabelText('Edit gap before accepting (optional)');
  expect(screen.getByText(/PROVISIONAL.*LOW confidence/)).toBeInTheDocument();
  await user.clear(edit); await user.type(edit, 'A user-reviewed bounded gap.'); await user.click(screen.getByText('Accept Gap'));
  await waitFor(() => expect(api.patch).toHaveBeenCalledWith('/projects/p1/research-gap', { action: 'ACCEPT', text: 'A user-reviewed bounded gap.', expectedRevision: 1 }));
  expect(api.post).not.toHaveBeenCalled();
});
it('preserves selected-source restrictions for discovery', async () => {
  vi.mocked(api.get).mockResolvedValue({ data: null });
  vi.mocked(documentApi.list).mockResolvedValue({ content: [{ id: 'd1', title: 'Selected evidence' }] } as never);
  mount(); const user = userEvent.setup(); await user.click(screen.getByText('Review / Discover Research Gap'));
  await screen.findByLabelText('Gap evidence scope'); await user.selectOptions(screen.getByLabelText('Gap evidence scope'), 'SELECTED_DOCUMENTS');
  expect(screen.getByText('Discover Provisional Gap')).toBeDisabled();
  await user.click(await screen.findByLabelText('Selected evidence')); await user.click(screen.getByText('Discover Provisional Gap'));
  await waitFor(() => expect(api.post).toHaveBeenCalledWith('/projects/p1/research-gap', { reportId: 'r1', sourceScope: 'SELECTED_DOCUMENTS', documentIds: ['d1'] }));
});
it('protects an accepted gap from regeneration', async () => {
  vi.mocked(api.get).mockResolvedValue({ data: { ...gap, status: 'ACCEPTED' } }); mount();
  await userEvent.click(screen.getByText('Review / Discover Research Gap'));
  await screen.findByText(/ACCEPTED.*LOW confidence/);
  expect(screen.queryByLabelText('Gap evidence scope')).not.toBeInTheDocument(); expect(api.post).not.toHaveBeenCalled();
});
