import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { ReferenceDuplicateReview } from './ReferenceDuplicateReview';
import { reportApi } from '../../api/endpoints';

vi.mock('../../api/endpoints', () => ({ reportApi: { duplicateReferences: vi.fn(), mergeReferences: vi.fn() } }));
let client: QueryClient;
beforeEach(() => { vi.resetAllMocks(); client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } }); });
afterEach(() => { cleanup(); client.clear(); });
function renderReview() { return render(<QueryClientProvider client={client}><ReferenceDuplicateReview projectId="A" /></QueryClientProvider>); }
const group = { confidence: 'EXACT' as const, reason: 'EXACT DOI', references: [
  { id: 'canonical-a', projectReferenceId: 'link-a', title: 'Digitalisation in agriculture', doi: '10.1000/paper', year: 2024, metadataStatus: 'COMPLETE' },
  { id: 'canonical-b', projectReferenceId: 'link-b', title: 'Digitalisation in agriculture', doi: 'https://doi.org/10.1000/paper', year: 2024, metadataStatus: 'NEEDS_REVIEW' },
] };
it('shows an observable no-duplicates result for the current project', async () => {
  vi.mocked(reportApi.duplicateReferences).mockResolvedValue({ groups: [] }); renderReview();
  await userEvent.click(screen.getByRole('button', { name: 'Check Duplicates' }));
  expect(await screen.findByText('No duplicates found.')).toBeInTheDocument();
  expect(reportApi.duplicateReferences).toHaveBeenCalledWith('A');
});
it('reviews DOI matches, requires confirmation and refreshes counts and groups after merge', async () => {
  vi.mocked(reportApi.duplicateReferences).mockResolvedValueOnce({ groups: [group] }).mockResolvedValue({ groups: [] });
  vi.mocked(reportApi.mergeReferences).mockResolvedValue({ referencesMerged: 1 });
  client.setQueryData(['references', 'A', 'counts'], { total: 2 });
  client.setQueryData(['project-references', 'A'], ['old citation picker']);
  client.setQueryData(['draft-sources', 'A'], ['old source scope']);
  client.setQueryData(['project-references', 'B'], ['unrelated project']);
  renderReview(); const user = userEvent.setup();
  await user.click(screen.getByRole('button', { name: 'Check Duplicates' }));
  expect(await screen.findByText('1 duplicate group found.')).toBeInTheDocument();
  expect(screen.getByText('Match confidence: EXACT')).toBeInTheDocument();
  await user.click(screen.getByRole('button', { name: 'Review and Merge Group 1' }));
  expect(screen.getByRole('button', { name: 'Confirm Merge' })).toBeDisabled();
  await user.click(screen.getByRole('checkbox'));
  await user.click(screen.getByRole('button', { name: 'Confirm Merge' }));
  await waitFor(() => expect(reportApi.mergeReferences).toHaveBeenCalledWith('A', { survivorProjectReferenceId: 'link-a', redundantProjectReferenceIds: ['link-b'], confirmed: true }));
  expect(await screen.findByText('No duplicates found.')).toBeInTheDocument();
  expect(client.getQueryState(['references', 'A', 'counts'])?.isInvalidated).toBe(true);
  expect(client.getQueryState(['project-references', 'A'])?.isInvalidated).toBe(true);
  expect(client.getQueryState(['draft-sources', 'A'])?.isInvalidated).toBe(true);
  expect(client.getQueryState(['project-references', 'B'])?.isInvalidated).toBe(false);
});
it('keeps the review open and explains a failed merge', async () => {
  vi.mocked(reportApi.duplicateReferences).mockResolvedValue({ groups: [group] });
  vi.mocked(reportApi.mergeReferences).mockRejectedValue(new Error('Reference merge rolled back'));
  renderReview();
  await userEvent.click(screen.getByRole('button', { name: 'Check Duplicates' }));
  await userEvent.click(await screen.findByRole('button', { name: 'Review and Merge Group 1' }));
  await userEvent.click(screen.getByRole('checkbox'));
  await userEvent.click(screen.getByRole('button', { name: 'Confirm Merge' }));
  expect(await screen.findByRole('alert')).toHaveTextContent('rolled back');
  expect(screen.getByRole('dialog')).toBeInTheDocument();
});
