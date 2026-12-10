import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { act, cleanup, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { keepPreviousData, QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { ConversationSidebarSection } from './ConversationSidebarSection';
import { conversationApi } from '../../api/endpoints';
import type { ConversationStatus, ConversationSummary, PageResponse } from '../../types/api';

vi.mock('../../api/endpoints', () => ({ conversationApi: { list: vi.fn() } }));
let client: QueryClient;
const entry = (status: ConversationStatus): ConversationSummary => ({ id: status, userId: 'user', type: 'GENERAL', status, title: `${status} conversation` });
const page = (status: ConversationStatus): PageResponse<ConversationSummary> => ({ content: [entry(status)], page: 0, size: 12, totalElements: 1, totalPages: 1, first: true, last: true });
beforeEach(() => {
  vi.resetAllMocks();
  client = new QueryClient({ defaultOptions: { queries: { retry: false, placeholderData: keepPreviousData } } });
  vi.mocked(conversationApi.list).mockImplementation(async params => page(params?.status || 'ACTIVE'));
});
afterEach(() => { cleanup(); client.clear(); });
function show() { render(<QueryClientProvider client={client}><MemoryRouter><ConversationSidebarSection onNavigate={vi.fn()} /></MemoryRouter></QueryClientProvider>); }
it('switches Recent, Archived and Trash with one consistent active tab and isolated results', async () => {
  show(); const user = userEvent.setup();
  expect(await screen.findByText('ACTIVE conversation')).toBeInTheDocument();
  const tabs = within(screen.getByRole('tablist', { name: 'Conversation status' }));
  for (const [label, status] of [['Archived', 'ARCHIVED'], ['Trash', 'TRASHED'], ['Recent', 'ACTIVE']] as const) {
    await user.click(tabs.getByRole('tab', { name: label }));
    expect(await screen.findByText(`${status} conversation`)).toBeInTheDocument();
    expect(tabs.getByRole('tab', { name: label })).toHaveAttribute('aria-selected', 'true');
    expect(tabs.getAllByRole('tab').filter(tab => tab.getAttribute('aria-selected') === 'true')).toHaveLength(1);
    expect(tabs.getAllByRole('tab').every(tab => tab.className === 'conversation-status-tab')).toBe(true);
    for (const other of ['ACTIVE', 'ARCHIVED', 'TRASHED'].filter(s => s !== status)) expect(screen.queryByText(`${other} conversation`)).not.toBeInTheDocument();
    expect(conversationApi.list).toHaveBeenLastCalledWith({ status, q: undefined, page: 0, size: 12 });
  }
});
it('does not show previous results or late archived responses under Trash', async () => {
  let finish!: (data: PageResponse<ConversationSummary>) => void;
  vi.mocked(conversationApi.list).mockImplementation(params => params?.status === 'ARCHIVED' ? new Promise(resolve => { finish = resolve; }) : Promise.resolve(page(params?.status || 'ACTIVE')));
  show(); await screen.findByText('ACTIVE conversation');
  await userEvent.click(screen.getByRole('tab', { name: 'Archived' }));
  expect(screen.queryByText('ACTIVE conversation')).not.toBeInTheDocument();
  expect(screen.getByRole('status')).toHaveTextContent('Loading');
  await userEvent.click(screen.getByRole('tab', { name: 'Trash' }));
  await screen.findByText('TRASHED conversation');
  await act(async () => finish(page('ARCHIVED')));
  expect(screen.queryByText('ARCHIVED conversation')).not.toBeInTheDocument();
  expect(screen.getByText('TRASHED conversation')).toBeInTheDocument();
});
it('supports arrow/Home/End navigation and focuses the active tab', async () => {
  show(); await screen.findByText('ACTIVE conversation');
  const recent = screen.getByRole('tab', { name: 'Recent' }); recent.focus();
  await userEvent.keyboard('{ArrowRight}');
  expect(screen.getByRole('tab', { name: 'Archived' })).toHaveFocus();
  expect(await screen.findByText('ARCHIVED conversation')).toBeInTheDocument();
  await userEvent.keyboard('{End}'); expect(screen.getByRole('tab', { name: 'Trash' })).toHaveFocus();
  await userEvent.keyboard('{Home}'); expect(recent).toHaveFocus();
  await userEvent.keyboard('{ArrowLeft}'); expect(screen.getByRole('tab', { name: 'Trash' })).toHaveFocus();
});
it('shows an error and retry rather than stale content or a misleading empty result', async () => {
  vi.mocked(conversationApi.list).mockRejectedValueOnce(new Error('Offline')).mockResolvedValue(page('ACTIVE'));
  show(); expect(await screen.findByRole('alert')).toHaveTextContent('Unable to load');
  expect(screen.queryByText('No recent conversations')).not.toBeInTheDocument();
  await userEvent.click(screen.getByRole('button', { name: 'Retry' }));
  await waitFor(() => expect(screen.getByText('ACTIVE conversation')).toBeInTheDocument());
});
