import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { ReferenceArchiveButton } from './ReferenceArchiveButton';
import { reportApi } from '../../api/endpoints';
vi.mock('../../api/endpoints', () => ({ reportApi: { referenceUsage: vi.fn(), archiveReference: vi.fn() } }));
let client: QueryClient;
beforeEach(() => { vi.resetAllMocks(); client = new QueryClient({ defaultOptions: { mutations: { retry: false } } }); });
afterEach(() => { cleanup(); client.clear(); });
function show() { render(<QueryClientProvider client={client}><ReferenceArchiveButton projectId="A" projectReferenceId="link" title="Source" /></QueryClientProvider>); }
it('shows binding counts and prevents removing references in use', async () => {
  vi.mocked(reportApi.referenceUsage).mockResolvedValue({ bindingCount: 3 }); show();
  await userEvent.click(screen.getByRole('button', { name: 'Remove' }));
  expect(await screen.findByText(/3 citation\/evidence bindings/)).toBeInTheDocument();
  expect(screen.getByRole('button', { name: 'Confirm Removal' })).toBeDisabled();
  expect(reportApi.archiveReference).not.toHaveBeenCalled();
});
it('confirms removal of an unused project association and refreshes counts', async () => {
  vi.mocked(reportApi.referenceUsage).mockResolvedValue({ bindingCount: 0 });
  vi.mocked(reportApi.archiveReference).mockResolvedValue({});
  client.setQueryData(['references', 'A', 'counts'], { total: 1 });show();
  await userEvent.click(screen.getByRole('button', { name: 'Remove' }));
  await screen.findByText(/0 citation\/evidence bindings/);
  await userEvent.click(screen.getByRole('button', { name: 'Confirm Removal' }));
  await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
  expect(reportApi.archiveReference).toHaveBeenCalledWith('link');
  expect(client.getQueryState(['references', 'A', 'counts'])?.isInvalidated).toBe(true);
});
