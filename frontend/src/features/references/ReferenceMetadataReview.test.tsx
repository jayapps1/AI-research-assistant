import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { CanonicalReferencePreview } from './CanonicalReferencePreview';
import { ReferenceMetadataReview, type MetadataPreview } from './ReferenceMetadataReview';
import { reportApi } from '../../api/endpoints';
vi.mock('../../api/endpoints', () => ({ reportApi: { referenceMetadataHistory: vi.fn(async () => ({ doiStatus: 'DOI_UNKNOWN', fields: [], candidates: [], corrections: [] })), previewReferenceMetadata: vi.fn(), applyReferenceMetadata: vi.fn(), formatCitation: vi.fn() } }));
let client: QueryClient;
const applied = vi.fn();
const preview: MetadataPreview = { proposalId: 'proposal', changes: [
  { field: 'authors', current: [], proposed: [{ familyName: 'Mensah', givenName: 'Ama' }], currentSource: 'PDF', proposedSource: 'RIS', changed: true, protectedValue: false },
  { field: 'title', current: 'Confirmed title', proposed: 'Imported title', currentSource: 'USER_CONFIRMED', proposedSource: 'RIS', changed: true, protectedValue: true },
], assessment: { status: 'VERIFIED', citationReady: true, issues: [] }, identifierConflict: false, duplicateProjectReferenceIds: [] };
beforeEach(() => { vi.resetAllMocks(); client = new QueryClient({ defaultOptions: { mutations: { retry: false } } }); vi.mocked(reportApi.previewReferenceMetadata).mockResolvedValue(preview); vi.mocked(reportApi.applyReferenceMetadata).mockResolvedValue({} as never); });
afterEach(() => { cleanup(); client.clear(); });
function page() { render(<QueryClientProvider client={client}><ReferenceMetadataReview projectId="project-a" referenceId="same-reference" onApplied={applied} /></QueryClientProvider>); }
it('looks up scholarly candidates for the same reference without applying them automatically',async()=>{page();await userEvent.click(screen.getByRole('button',{name:'Look Up Bibliographic Metadata'}));await userEvent.click(screen.getByRole('button',{name:'Compare Metadata'}));await screen.findByText('Current → Imported');expect(reportApi.previewReferenceMetadata).toHaveBeenCalledWith('same-reference',{source:'LOOKUP',content:''});expect(reportApi.applyReferenceMetadata).not.toHaveBeenCalled();});
it('compares DOI candidates without mutation and Keep Current makes no apply request', async () => {
  page(); await userEvent.type(screen.getByLabelText('DOI or DOI URL'), 'https://doi.org/10.1000/test');
  await userEvent.click(screen.getByRole('button', { name: 'Compare Metadata' }));
  expect(await screen.findByText('Current → Imported')).toBeInTheDocument();
  expect(reportApi.previewReferenceMetadata).toHaveBeenCalledWith('same-reference', { source: 'DOI', doi: 'https://doi.org/10.1000/test' });
  expect(screen.getByLabelText('Apply title')).toBeDisabled();
  await userEvent.click(screen.getByRole('button', { name: 'Keep Current' }));
  expect(reportApi.applyReferenceMetadata).not.toHaveBeenCalled();
});
it.each([['Import RIS', 'RIS'], ['Import BibTeX', 'BIBTEX'], ['Import EndNote', 'ENDNOTE_XML']])('supports %s after upload on the existing reference', async (label, source) => {
  page(); await userEvent.click(screen.getByRole('button', { name: label }));
  await userEvent.type(screen.getByLabelText('Citation record'), 'citation record');
  await userEvent.click(screen.getByRole('button', { name: 'Compare Metadata' }));
  expect(await screen.findByText('Current → Imported')).toBeInTheDocument();
  await userEvent.click(screen.getByRole('button', { name: 'Apply Selected' }));
  await waitFor(() => expect(applied).toHaveBeenCalledOnce());
  expect(reportApi.previewReferenceMetadata).toHaveBeenCalledWith('same-reference', { source, content: 'citation record' });
  expect(reportApi.applyReferenceMetadata).toHaveBeenCalledWith('same-reference', { proposalId: 'proposal', fields: ['authors'], replaceStrongerMetadata: false, confirmIdentifierChange: false });
});
it('requires explicit permission before applying stronger fields and invalidates project views', async () => {
  client.setQueryData(['references', 'project-a'], ['old']); client.setQueryData(['references', 'project-b'], ['other']);
  page(); await userEvent.type(screen.getByLabelText('DOI or DOI URL'), '10.1000/test');
  await userEvent.click(screen.getByRole('button', { name: 'Compare Metadata' }));
  await screen.findByText('Current → Imported');
  await userEvent.click(screen.getByLabelText('Allow replacing stronger or user-confirmed values in this comparison'));
  await userEvent.click(screen.getByRole('button', { name: 'Apply All Available' }));
  await waitFor(() => expect(applied).toHaveBeenCalledOnce());
  expect(reportApi.applyReferenceMetadata).toHaveBeenCalledWith('same-reference', expect.objectContaining({ fields: ['authors', 'title'], replaceStrongerMetadata: true }));
  expect(client.getQueryState(['references', 'project-a'])?.isInvalidated).toBe(true);
  expect(client.getQueryState(['references', 'project-b'])?.isInvalidated).toBe(false);
});
it('re-scans existing PDF metadata and explains failures while preserving research content', async () => {
  vi.mocked(reportApi.previewReferenceMetadata).mockRejectedValue(new Error('PDF metadata unavailable; source retained'));
  page(); await userEvent.click(screen.getByRole('button', { name: 'Re-scan PDF' }));
  await userEvent.click(screen.getByRole('button', { name: 'Compare Metadata' }));
  expect(await screen.findByRole('alert')).toHaveTextContent('source retained');
  expect(reportApi.previewReferenceMetadata).toHaveBeenCalledWith('same-reference', { source: 'PDF_RESCAN', content: '' });
  expect(reportApi.applyReferenceMetadata).not.toHaveBeenCalled();
});
it('accepts uploaded metadata files and supports tagged EndNote', async () => {
  page(); await userEvent.click(screen.getByRole('button', { name: 'Import EndNote' }));
  await userEvent.selectOptions(screen.getByLabelText('EndNote format'), 'ENDNOTE_TAGGED');
  const file = new File(['%T Research methods'], 'paper.enw', { type: 'text/plain' });
  Object.defineProperty(file, 'text', { value: async () => '%T Research methods' });
  await userEvent.upload(screen.getByLabelText('Upload citation metadata'), file);
  await waitFor(() => expect(screen.getByLabelText('Citation record')).toHaveValue('%T Research methods'));
  await userEvent.click(screen.getByRole('button', { name: 'Compare Metadata' }));
  await screen.findByText('Current → Imported');
  expect(reportApi.previewReferenceMetadata).toHaveBeenCalledWith('same-reference', { source: 'ENDNOTE_TAGGED', content: '%T Research methods' });
});

it('compares explicit DOI removal and refreshes citation and metadata queries after apply', async () => {
  client.setQueryData(['reference-metadata', 'project-a', 'same-reference'], { doiStatus: 'DOI_PENDING', fields: [], candidates: [], corrections: [] });
  client.setQueryData(['report-quality', 'report'], {});
  vi.mocked(reportApi.previewReferenceMetadata).mockResolvedValue({ ...preview, changes: [{ field: 'doi', current: '10.1000/rejected', proposed: null, currentSource: 'PDF', proposedSource: 'USER_REMOVED', protectedValue: false, changed: true }] });
  page(); await userEvent.click(screen.getByRole('button', { name: 'Remove DOI' }));
  expect(screen.getByText(/will not restore it/)).toBeInTheDocument();
  await userEvent.click(screen.getByRole('button', { name: 'Compare Metadata' }));
  await screen.findByLabelText('Apply doi');
  await userEvent.click(screen.getByRole('button', { name: 'Apply Selected' }));
  await waitFor(() => expect(applied).toHaveBeenCalledOnce());
  expect(reportApi.previewReferenceMetadata).toHaveBeenCalledWith('same-reference', { source: 'REMOVE_DOI', content: '' });
  expect(reportApi.applyReferenceMetadata).toHaveBeenCalledWith('same-reference', expect.objectContaining({ fields: ['doi'] }));
  expect(client.getQueryState(['report-quality', 'report'])?.isInvalidated).toBe(true);
});

it('blocks ambiguous publication replacement before sending an apply request', async () => {
  vi.mocked(reportApi.previewReferenceMetadata).mockResolvedValue({ ...preview, identityRelationship: 'AMBIGUOUS' });
  page(); await userEvent.type(screen.getByLabelText('DOI or DOI URL'), '10.1000/candidate');
  await userEvent.click(screen.getByRole('button', { name: 'Compare Metadata' }));
  expect(await screen.findByText(/publication identity is ambiguous or different/)).toBeInTheDocument();
  expect(screen.getByRole('button', { name: 'Apply Selected' })).toBeDisabled();
  expect(reportApi.applyReferenceMetadata).not.toHaveBeenCalled();
});
it('refetches the mounted canonical citation preview immediately after applying metadata', async () => {
  vi.mocked(reportApi.formatCitation).mockResolvedValue({ metadataComplete: true, text: 'Original citation' } as never);
  vi.mocked(reportApi.applyReferenceMetadata).mockImplementation(async () => {
    vi.mocked(reportApi.formatCitation).mockResolvedValue({ metadataComplete: true, text: 'Corrected citation' } as never);
    return {} as never;
  });
  render(<QueryClientProvider client={client}><ReferenceMetadataReview projectId="project-a" referenceId="same-reference" onApplied={applied} />
    <CanonicalReferencePreview projectId="project-a" referenceId="same-reference" style="APA_7" number={1} ready /></QueryClientProvider>);
  await screen.findByText('Original citation');
  await userEvent.type(screen.getByLabelText('DOI or DOI URL'), '10.1000/candidate');
  await userEvent.click(screen.getByRole('button', { name: 'Compare Metadata' }));
  await screen.findByLabelText('Apply authors');
  await userEvent.click(screen.getByRole('button', { name: 'Apply Selected' }));
  expect(await screen.findByText('Corrected citation')).toBeInTheDocument();
  expect(reportApi.formatCitation).toHaveBeenCalledTimes(2);
});
