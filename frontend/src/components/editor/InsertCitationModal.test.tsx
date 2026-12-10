import { afterEach, expect, it, vi } from 'vitest';
import { cleanup, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { reportApi } from '../../api/endpoints';
import { InsertCitationModal } from './InsertCitationModal';
vi.mock('../../api/endpoints', () => ({ reportApi: { references: vi.fn(), formatCitation: vi.fn() } }));
afterEach(() => { cleanup(); vi.resetAllMocks(); });
it('keeps an unready source binding without manufacturing an author or citation label', async () => {
  vi.mocked(reportApi.references).mockResolvedValue({ content: [{ id: 'canonical', projectReferenceId: 'project-link', title: 'Useful source', citationReady: false, metadataStatus: 'INVALID', authors: [{ familyName: 'AGRICULTURAL' }], year: 2006 }] } as never);
  vi.mocked(reportApi.formatCitation).mockResolvedValue({ text: '', metadataComplete: false, warnings: ['Author text needs review'] });
  const select = vi.fn(); const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(<QueryClientProvider client={client}><InsertCitationModal open onClose={() => {}} projectId="A" citationStyle="APA_7" onSelectReference={select} /></QueryClientProvider>);
  expect(await screen.findByText('Citation metadata needs review')).toBeInTheDocument();
  await userEvent.click(screen.getByText('Useful source'));
  await userEvent.click(screen.getByRole('button', { name: 'Insert Citation' }));
  await waitFor(() => expect(select).toHaveBeenCalledWith({ id: 'canonical', citationKey: undefined, title: 'Useful source', label: '' }));
  expect(reportApi.formatCitation).toHaveBeenCalledWith(expect.objectContaining({ referenceId: 'project-link' }));
  expect(screen.queryByText('(AGRICULTURAL, 2006)')).not.toBeInTheDocument(); client.clear();
});
it('uses the server canonical citation renderer and respects source exclusion', async () => {
  vi.mocked(reportApi.references).mockResolvedValue({ content: [{ id: 'excluded', title: 'Excluded paper', citationReady: true, availableForCitation: false }] } as never);
  const select = vi.fn();const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(<QueryClientProvider client={client}><InsertCitationModal open onClose={() => {}} projectId="A" onSelectReference={select} /></QueryClientProvider>);
  await userEvent.click(await screen.findByText('Excluded paper'));
  expect(screen.getByRole('button', { name: 'Insert Citation' })).toBeDisabled();expect(select).not.toHaveBeenCalled();client.clear();
});
