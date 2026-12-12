import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { beforeEach, expect, it, vi } from 'vitest';
import { TemplateIntelligencePanel } from './TemplateIntelligencePanel';
import { templateIntelligenceApi } from '../../api/endpoints';
vi.mock('../../api/endpoints', () => ({ templateIntelligenceApi: { recommendations: vi.fn(), workflow: vi.fn(), preview: vi.fn(), apply: vi.fn() } }));
const impact = { templateId: 't', currentTemplate: 'General', newTemplate: 'Software', newRequiredAreas: ['Testing'], existingContentPreserved: ['Background'], potentialConflicts: ['Review methodology mapping'], preservationMessage: 'All existing content and citations are preserved.' };
beforeEach(() => {
  vi.clearAllMocks();
  vi.mocked(templateIntelligenceApi.recommendations).mockResolvedValue([{ templateId: 't', templateName: 'Software', compatibilityScore: 50, recommended: true, matchingReasons: ['Project type: SOFTWARE_SYSTEM_DEVELOPMENT'], warnings: ['Methodology mismatch'], missingCompatibilityInformation: ['Institution unknown'], supportedWorkspaceType: ['ACADEMIC_PROJECT'], supportedProjectType: ['SOFTWARE_SYSTEM_DEVELOPMENT'], finalDocumentType: 'ACADEMIC_PROJECT_REPORT' }]);
  vi.mocked(templateIntelligenceApi.workflow).mockResolvedValue({ projectId: 'p', templateId: 'old', templateName: 'General', projectStage: 'DRAFT', researchDesign: null, modules: [], sectionRequirements: [], warnings: [] });
  vi.mocked(templateIntelligenceApi.preview).mockResolvedValue(impact);
  vi.mocked(templateIntelligenceApi.apply).mockResolvedValue(impact);
});
function show() { return render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><TemplateIntelligencePanel projectId="p" /></QueryClientProvider>); }
it('shows recommendation, server explanation and warning', async () => {
  show(); expect(await screen.findByText('Recommended Template: Software')).toBeInTheDocument();
  expect(screen.getByText('Project type: SOFTWARE_SYSTEM_DEVELOPMENT')).toBeInTheDocument();
  expect(screen.getByText('Methodology mismatch')).toBeInTheDocument();
  expect(screen.getByText('Institution unknown')).toBeInTheDocument();
});
it('previews preservation and cancels without applying', async () => {
  show(); fireEvent.click(await screen.findByRole('button', { name: 'Use Recommended Template' }));
  expect(await screen.findByText(impact.preservationMessage)).toBeInTheDocument();
  expect(screen.getByText('Background')).toBeInTheDocument(); expect(screen.getByText('Testing')).toBeInTheDocument();
  fireEvent.click(screen.getByRole('button', { name: 'Cancel template change' }));
  expect(templateIntelligenceApi.apply).not.toHaveBeenCalled();
});
it('applies only after preview confirmation', async () => {
  show(); fireEvent.click(await screen.findByRole('button', { name: 'Use Recommended Template' }));
  fireEvent.click(await screen.findByRole('button', { name: 'Apply Template' }));
  await waitFor(() => expect(templateIntelligenceApi.apply).toHaveBeenCalledWith('p', 't'));
  expect(await screen.findByRole('status')).toHaveTextContent(impact.preservationMessage);
});
