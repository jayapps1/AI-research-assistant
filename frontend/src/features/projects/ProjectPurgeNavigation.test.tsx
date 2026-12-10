import { afterEach, expect, it, vi } from 'vitest';
import { act, cleanup, render, screen, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter, useLocation } from 'react-router-dom';
import { ActiveProjectProvider, useActiveProject } from './ActiveProjectProvider';
import { clearProjectClientState } from './projectClientState';

vi.mock('../../auth/AuthProvider', () => ({ useOptionalAuth: () => ({ user: { id: 'user' } }) }));
vi.mock('../workspaces/WorkspaceProvider', () => ({ useWorkspace: () => ({ selectedWorkspaceId: 'ws' }) }));
vi.mock('../../api/endpoints', () => ({ projectApi: { list: vi.fn(async () => ({ content: [
  { id: 'a', title: 'Project A', status: 'ACTIVE' }, { id: 'b', title: 'Project B', status: 'ACTIVE' },
] })) } }));
afterEach(() => { cleanup(); localStorage.clear(); });
function Probe() {
  const context = useActiveProject();
  return <><span>{useLocation().pathname}</span><span>active:{context.projectId}</span>
    {context.authorizedProjects.map(project => <span key={project.id}>{project.title}</span>)}</>;
}
it('clears selection, navigates away, preserves the other project and invalidates only deleted project data', async () => {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  client.setQueryData(['project', 'a'], { id: 'a' });
  client.setQueryData(['project', 'b'], { id: 'b' });
  render(<QueryClientProvider client={client}><MemoryRouter initialEntries={['/app/projects/a']}>
    <ActiveProjectProvider><Probe /></ActiveProjectProvider></MemoryRouter></QueryClientProvider>);
  await screen.findByText('active:a');
  act(() => clearProjectClientState(client, 'a'));
  await waitFor(() => expect(screen.getByText('/app/projects')).toBeInTheDocument());
  expect(screen.queryByText('Project A')).not.toBeInTheDocument();
  expect(screen.getByText('Project B')).toBeInTheDocument();
  expect(client.getQueryData(['project', 'a'])).toBeUndefined();
  expect(client.getQueryData(['project', 'b'])).toEqual({ id: 'b' });
  expect(localStorage.getItem('activeProject:user:ws')).toBeNull();
  client.clear();
});
