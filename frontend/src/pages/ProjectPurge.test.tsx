import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { ProjectsPage } from './DashboardPages';
import { projectApi } from '../api/endpoints';

vi.mock('../features/workspaces/WorkspaceProvider', () => ({ useWorkspace: () => ({ selectedWorkspace: { id: 'ws', name: 'Workspace' } }) }));
vi.mock('../features/projects/CreateProjectModal', () => ({ CreateProjectModal: () => null }));
vi.mock('../api/endpoints', () => ({ projectApi: { list: vi.fn(), permanentDelete: vi.fn() }, dashboardApi: {}, reportApi: {}, billingApi: {} }));
let client: QueryClient;
beforeEach(() => {
  vi.resetAllMocks();
  client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  vi.mocked(projectApi.list).mockResolvedValue({ content: [{ id: 'p', title: 'Disposable Project', status: 'TRASHED' }], totalPages: 1 } as never);
});
afterEach(() => { cleanup(); client.clear(); });
async function open() {
  render(<QueryClientProvider client={client}><MemoryRouter><ProjectsPage /></MemoryRouter></QueryClientProvider>);
  await userEvent.click(await screen.findByRole('button', { name: 'Permanent Delete' }, { timeout: 5000 }));
  return within(screen.getByRole('dialog'));
}
it('requires explicit confirmation and preserves the modal and request ID on failure', async () => {
  vi.mocked(projectApi.permanentDelete).mockRejectedValue(Object.assign(new Error('Purge rolled back'), { requestId: 'req-1' }));
  const modal = await open();
  expect(modal.getByText(/reports, documents, conversations/)).toBeInTheDocument();
  expect(modal.getByRole('button', { name: 'Permanent Delete' })).toBeDisabled();
  await userEvent.type(modal.getByRole('textbox'), 'wrong');
  expect(modal.getByRole('button', { name: 'Permanent Delete' })).toBeDisabled();
  await userEvent.clear(modal.getByRole('textbox'));
  await userEvent.type(modal.getByRole('textbox'), 'DELETE');
  await userEvent.click(modal.getByRole('button', { name: 'Permanent Delete' }));
  expect(await modal.findByText(/Purge rolled back.*req-1/)).toBeInTheDocument();
  expect(projectApi.permanentDelete).toHaveBeenCalledWith('p', 'DELETE');
});
it('accepts exact title, blocks duplicate submissions, closes and removes deleted project cache', async () => {
  let finish!: () => void;
  vi.mocked(projectApi.permanentDelete).mockImplementation(() => new Promise<void>(resolve => { finish = resolve; }));
  client.setQueryData(['project', 'p'], { id: 'p' });
  client.setQueryData(['report-structure', 'report-id'], { projectId: 'p' });
  const modal = await open();
  await userEvent.type(modal.getByRole('textbox'), 'Disposable Project');
  await userEvent.click(modal.getByRole('button', { name: 'Permanent Delete' }));
  expect(modal.getByRole('button', { name: 'Deleting project...' })).toBeDisabled();
  vi.mocked(projectApi.list).mockResolvedValue({ content: [], totalPages: 1 } as never);
  finish();
  await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
  expect(client.getQueryData(['project', 'p'])).toBeUndefined();
  expect(client.getQueryData(['report-structure', 'report-id'])).toBeUndefined();
  expect(projectApi.permanentDelete).toHaveBeenCalledTimes(1);
});

it('uses the structured failure code without parsing server text', async () => {
  vi.mocked(projectApi.permanentDelete).mockRejectedValue(Object.assign(new Error('opaque server text'), { code: 'PROJECT_PURGE_EXTERNAL_REFERENCE', requestId: 'req-coded' }));
  const modal = await open();
  await userEvent.type(modal.getByRole('textbox'), 'DELETE');
  await userEvent.click(modal.getByRole('button', { name: 'Permanent Delete' }));
  expect(await modal.findByText(/another resource still references this project.*req-coded/)).toBeInTheDocument();
  expect(screen.queryByText('opaque server text')).not.toBeInTheDocument();
});
