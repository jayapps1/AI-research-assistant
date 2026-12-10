import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { AcademicQualityPanel } from './AcademicQualityPanel';
import { reportApi } from '../../api/endpoints';
import type { AcademicQualityView } from '../../types/academic';
vi.mock('../../api/endpoints', () => ({ reportApi: { academicQuality: vi.fn(), reviewAcademicQuality: vi.fn() } }));
let client: QueryClient;
const view: AcademicQualityView = { reportId: 'report', documentType: 'RESEARCH_PROPOSAL', policy: 'RESEARCH', fingerprint: 'version-a', findings: [
  { key: 'mapping:q6', severity: 'WARNING', code: 'UNMAPPED_QUESTION', message: 'Question 6 is not clearly mapped to an objective.', artifactId: 'q6', relatedIds: [], ignored: false },
  { key: 'dup:section', severity: 'WARNING', code: 'SUBSTANTIAL_SECTION_REPETITION', message: 'Possible substantial repetition across sections.', artifactId: 'section', relatedIds: ['other'], ignored: false },
  { key: 'citation:ref', severity: 'ERROR', code: 'INCOMPLETE_CITED_REFERENCE_METADATA', message: 'A cited reference requires metadata review.', artifactId: 'reference', relatedIds: [], ignored: false },
] };
beforeEach(() => { vi.resetAllMocks(); client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } }); vi.mocked(reportApi.academicQuality).mockResolvedValue(view); });
afterEach(() => { cleanup(); client.clear(); });
function renderPanel(onEdit = vi.fn(() => false)) { render(<QueryClientProvider client={client}><AcademicQualityPanel reportId="report" onEdit={onEdit} /></QueryClientProvider>);return onEdit; }
async function open() { await userEvent.click(screen.getByText('Academic Quality Review'));await screen.findByText('Question 6 is not clearly mapped to an objective.'); }
it('runs universal checks on demand and shows proposal, alignment, duplication and citation findings', async () => {
  renderPanel();expect(reportApi.academicQuality).not.toHaveBeenCalled();await open();
  expect(screen.getByText(/Use proposed\/planned language/)).toBeInTheDocument();
  expect(screen.getByText('Possible substantial repetition across sections.')).toBeInTheDocument();
  expect(screen.getByText('A cited reference requires metadata review.')).toBeInTheDocument();
  expect(screen.getAllByRole('button', { name: 'Ignore for This Version' })).toHaveLength(2);
});
it('reviews and edits the target section without rewriting it', async () => {
  const edit = renderPanel(vi.fn(() => true));await open();
  await userEvent.click(screen.getAllByRole('button', { name: 'Edit' })[0]);
  expect(edit).toHaveBeenCalledWith('q6', 'UNMAPPED_QUESTION');expect(reportApi.reviewAcademicQuality).not.toHaveBeenCalled();
});
it('ignores only advisory findings for the returned document/context fingerprint', async () => {
  vi.mocked(reportApi.reviewAcademicQuality).mockResolvedValue({ ...view, findings: view.findings.map(f => ({ ...f, ignored: f.key === 'mapping:q6' })) });
  renderPanel();await open();await userEvent.click(screen.getAllByRole('button', { name: 'Ignore for This Version' })[0]);
  await screen.findByText(/Ignored for this document\/context version/);
  expect(reportApi.reviewAcademicQuality).toHaveBeenCalledWith('report', { issueKey: 'mapping:q6', fingerprint: 'version-a', action: 'IGNORE' });
  expect(screen.getByRole('button', { name: 'Reopen' })).toBeInTheDocument();
});
it('keeps stale-review errors visible and provides a usable reference-review action', async () => {
  vi.mocked(reportApi.reviewAcademicQuality).mockRejectedValue(new Error('Project/document context changed. Review again.'));
  renderPanel();await open();await userEvent.click(screen.getAllByRole('button', { name: 'Ignore for This Version' })[0]);
  expect(await screen.findByRole('alert')).toHaveTextContent('context changed');
  await userEvent.click(screen.getAllByRole('button', { name: 'Review' })[2]);
  expect(screen.getByRole('link', { name: 'Review References' })).toHaveAttribute('href', '/app/references');
});
it.each(['SOFTWARE', 'ENGINEERING', 'BUSINESS', 'GENERAL', 'COURSEWORK'])('uses the same quality UI for %s', async policy => {
  vi.mocked(reportApi.academicQuality).mockResolvedValue({ ...view, policy, documentType: policy === 'COURSEWORK' ? 'COURSEWORK_REPORT' : 'FINAL_PROJECT_REPORT', findings: [] });
  renderPanel();await userEvent.click(screen.getByText('Academic Quality Review'));
  await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('No issues detected'));
  if (policy === 'COURSEWORK') expect(screen.getByText(/A full research project is not required/)).toBeInTheDocument();
  else expect(screen.getByText(/Completed-work claims require actual project records/)).toBeInTheDocument();
});
it('shows missing methodology and timeline inputs separately from claim support',async()=>{
  vi.mocked(reportApi.academicQuality).mockResolvedValue({...view,completeness:[{sectionId:'method',kind:'METHODOLOGY',status:'NEEDS_PROJECT_INPUT',missingItems:['Sampling method']},{sectionId:'plan',kind:'TIMELINE',status:'PARTIAL',missingItems:['Activity durations']}],claimSupport:[{sectionId:'section',referenceId:'reference',claim:'A context-specific external claim.',evidence:'An unrelated source passage.',status:'UNSUPPORTED',reason:'The context is not established by this passage.'}]});
  renderPanel();await userEvent.click(screen.getByText('Academic Quality Review'));await screen.findByText('Methodology and Schedule Completeness');await userEvent.click(screen.getByText('Methodology and Schedule Completeness'));expect(screen.getByText('Sampling method')).toBeInTheDocument();expect(screen.getByText('Activity durations')).toBeInTheDocument();await userEvent.click(screen.getByText('Claim and Source Support'));expect(screen.getByText('UNSUPPORTED')).toBeInTheDocument();expect(screen.getByText('A context-specific external claim.')).toBeInTheDocument();
});

it('routes bibliography duplicate review to References and keeps template errors non-ignorable', async () => {
  vi.mocked(reportApi.academicQuality).mockResolvedValue({ ...view, findings: [
    { ...view.findings[1], code: 'DUPLICATE_BIBLIOGRAPHY_ENTRY', key: 'bibliography', artifactId: 'reference' },
    { ...view.findings[2], code: 'TEMPLATE_REQUIRED_SECTION_EMPTY', key: 'template', message: 'Complete the template-required section.' },
  ] });
  renderPanel();await userEvent.click(screen.getByText('Academic Quality Review'));
  await screen.findByText('Complete the template-required section.');
  expect(screen.getAllByRole('button', { name: 'Ignore for This Version' })).toHaveLength(1);
  await userEvent.click(screen.getAllByRole('button', { name: 'Review' })[0]);
  expect(screen.getByRole('link', { name: 'Review References' })).toHaveAttribute('href', '/app/references');
});
