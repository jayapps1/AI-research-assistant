import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { ReferencesPage } from './OperationsPages';
import { projectApi, reportApi } from '../api/endpoints';
import { clearProjectClientState } from '../features/projects/projectClientState';

const selection = vi.hoisted(() => ({ projectId: 'A' }));
vi.mock('../hooks/useProjectId', () => ({ useProjectId: () => selection.projectId }));
vi.mock('../api/endpoints', () => ({
  projectApi: { get: vi.fn() }, reportApi: { references: vi.fn(), referenceCounts: vi.fn(), duplicateReferences: vi.fn() }, analysisApi: {}, notificationApi: {},
}));
let client: QueryClient;
beforeEach(() => {
  vi.resetAllMocks(); selection.projectId = 'A'; client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  vi.mocked(projectApi.get).mockImplementation(async id => ({ id, title: `Project ${id}` }) as never);
  vi.mocked(reportApi.references).mockImplementation(async id => ({ content: id === 'A' ? [{ id: 'canonical', projectReferenceId: 'link', title: 'Project A exclusive paper', year: 2024, authors: [{ familyName: 'Mensah' }] }] : [], totalElements: id === 'A' ? 1 : 0 }) as never);
  vi.mocked(reportApi.referenceCounts).mockImplementation(async id => ({ total: id === 'A' ? 1 : 0, research: id === 'A' ? 1 : 0, report: id === 'A' ? 1 : 0, needsReview: 0 }));
  vi.mocked(reportApi.duplicateReferences).mockResolvedValue({ groups: [] });
});
afterEach(() => { cleanup(); client.clear(); localStorage.clear(); });
function page() { return <QueryClientProvider client={client}><MemoryRouter><ReferencesPage /></MemoryRouter></QueryClientProvider>; }
it('does not carry reference lists, counts, edits or duplicate state from A into a fresh B', async () => {
  const view = render(page());
  expect(await screen.findByText('Project References (1 of 1)')).toBeInTheDocument();
  await userEvent.click(screen.getByRole('button', { name: 'Check Duplicates' }));
  expect(await screen.findByText('No duplicates found.')).toBeInTheDocument();
  selection.projectId = 'B'; view.rerender(page());
  expect(await screen.findByText('Project References (0 of 0)')).toBeInTheDocument();
  expect(screen.queryByText('Project A exclusive paper')).not.toBeInTheDocument();
  expect(screen.queryByText('No duplicates found.')).not.toBeInTheDocument();
  expect(reportApi.references).toHaveBeenLastCalledWith('B', 0, 100, { title: undefined });
});
it('clears deleted/trash project reference and selected-source caches while preserving other projects', () => {
  for (const key of ['references', 'selected-sources', 'evidence', 'rag-conversations', 'reports']) client.setQueryData([key, 'A'], ['owned']);
  client.setQueryData(['references', 'B'], ['unrelated']);
  localStorage.setItem('activeProject:user:workspace', 'A');
  clearProjectClientState(client, 'A');
  for (const key of ['references', 'selected-sources', 'evidence', 'rag-conversations', 'reports']) expect(client.getQueryData([key, 'A'])).toBeUndefined();
  expect(client.getQueryData(['references', 'B'])).toEqual(['unrelated']);
  expect(localStorage.getItem('activeProject:user:workspace')).toBeNull();
});

it('shows usable research content separately from invalid citation metadata without formatting malformed authors', async () => {
  vi.mocked(reportApi.references).mockResolvedValue({ content: [{ id: 'bad', projectReferenceId: 'bad-link', title: 'Useful scholarly evidence', authors: [{ familyName: 'AGRICULTURAL', givenName: 'FOOD' }], year: 2006, researchStatus: 'READY_FOR_RESEARCH', citationStatus: 'INVALID', citationReady: false, metadataStatus: 'INVALID', metadataIssues: [{ message: 'A heading may have been interpreted as an author.' }] }], totalElements: 1 } as never);
  render(page());
  expect(await screen.findByText('Useful scholarly evidence')).toBeInTheDocument();
  expect(screen.getByText(/Research status: READY FOR RESEARCH/)).toBeInTheDocument();
  expect(screen.getByText('A heading may have been interpreted as an author.')).toBeInTheDocument();
  expect(screen.getByRole('button', { name: 'Review Reference' })).toBeInTheDocument();
  expect(screen.queryByText('(AGRICULTURAL et al., 2006)')).not.toBeInTheDocument();
});
