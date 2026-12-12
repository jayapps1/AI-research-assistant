import { render, screen, cleanup, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, afterEach, expect, it, vi } from 'vitest';
import { DatasetWorkbenchPage } from './ResearchWorkbenches';
import { datasetApi, projectWorkApi } from '../api/endpoints';
import { workFixture } from '../test/projectWorkFixtures';
vi.mock('../hooks/useProjectId', () => ({ useProjectId: () => 'project-a' }));
vi.mock('../api/endpoints', () => ({ datasetApi: { list: vi.fn(), summary: vi.fn() }, projectWorkApi: { summary: vi.fn() }, analysisApi: {} }));
let client: QueryClient;
beforeEach(() => { vi.resetAllMocks(); client = new QueryClient({ defaultOptions: { queries: { retry: false } } }); vi.mocked(datasetApi.list).mockResolvedValue({ content: [{ id: 'first', name: 'First page dataset' }], page: 0, size: 20, totalElements: 21, totalPages: 2 }); vi.mocked(datasetApi.summary).mockResolvedValue({ datasetId: 'linked', recordCount: 3, variableCount: 2, missingValuesByVariable: {}, categoryCounts: {}, numericRanges: {} }); });
afterEach(() => { cleanup(); client.clear(); });
function show(id: string) { render(<QueryClientProvider client={client}><MemoryRouter initialEntries={[`/app/projects/project-a/data?datasetId=${id}`]}><DatasetWorkbenchPage /></MemoryRouter></QueryClientProvider>); }
it('opens a project-owned linked dataset even when it is outside the first metadata page', async () => { const data = workFixture(); data.datasets = [{ id: 'linked', name: 'Linked evaluation dataset', status: 'DRAFT', records: 3, variables: 2, targetRoute: '/app/projects/project-a/data?datasetId=linked' }]; vi.mocked(projectWorkApi.summary).mockResolvedValue(data); show('linked'); expect(await screen.findByRole('heading', { name: 'Linked evaluation dataset' }, { timeout: 10000 })).toBeInTheDocument(); await waitFor(() => expect(datasetApi.summary).toHaveBeenCalledWith('linked')); expect(datasetApi.summary).not.toHaveBeenCalledWith('first'); });
it('rejects a foreign or unknown dataset link without requesting its data', async () => { vi.mocked(projectWorkApi.summary).mockResolvedValue(workFixture()); show('foreign'); expect(await screen.findByText('Dataset unavailable in this project', {}, { timeout: 10000 })).toBeInTheDocument(); expect(datasetApi.summary).not.toHaveBeenCalled(); });
