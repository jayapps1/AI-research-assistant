import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, cleanup, fireEvent } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { reportApi, documentApi } from '../../api/endpoints';
import { visualReferenceApi } from '../../api/visualReferences';
import { TemporaryGenerationInstructions } from './TemporaryGenerationInstructions';
import { AcademicSectionDraftAssistant } from './AcademicSectionDraftAssistant';
vi.mock('../../api/endpoints', () => ({ reportApi: { generationCapabilities: vi.fn(), generateSection: vi.fn(), saveGeneratedPreview: vi.fn(), generateSubsections: vi.fn(), repairObjectiveHierarchy: vi.fn() }, documentApi: { list: vi.fn() } }));
vi.mock('../../api/visualReferences', () => ({ visualReferenceApi: { upload: vi.fn(), content: vi.fn(), remove: vi.fn() } }));
vi.mock('../../components/AssistantResponse', () => ({ AssistantResponse: ({ content, ariaLabel }: { content: string; ariaLabel: string }) => <article aria-label={ariaLabel}>{content}</article> }));
const result = { draftText: 'The reviewed academic draft.', previewQueryId: 'query-1', sourceIds: [], safetyPolicy: 'PREVIEW', savedAt: '2026-12-03T00:00:00Z', citations: [{ number: 1, documentId: 'doc-1', documentTitle: 'Research paper', metadataComplete: false }] };
const clients: QueryClient[] = [];
afterEach(() => { cleanup(); clients.splice(0).forEach(c => c.clear()); });
beforeEach(() => {
  vi.resetAllMocks();
  vi.mocked(visualReferenceApi.content).mockRejectedValue(new Error('No thumbnail'));
  vi.mocked(reportApi.generationCapabilities).mockResolvedValue({ semanticPurpose: 'OBJECTIVES', generationPolicy: 'PROJECT_DERIVED_AI', requiresSourceRetrieval: false, generationBasis: ['Project Brief', 'Approved Problem Statement', 'Project Aim / existing objectives', 'Active Template'] });
  vi.mocked(reportApi.generateSection).mockResolvedValue(result);
  vi.mocked(reportApi.saveGeneratedPreview).mockResolvedValue(result);
  vi.mocked(documentApi.list).mockResolvedValue({ content: [{ id: 'doc-1', title: 'Agricultural evidence' }], totalPages: 1 } as never);
});
function setup(hasContent = true) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } }); clients.push(client);
  const onSaved = vi.fn(), onClose = vi.fn();
  render(<QueryClientProvider client={client}><AcademicSectionDraftAssistant section={{ id: 'section-1', heading: '1.4 Main Objectives', revisionNumber: 5 }} projectId="project-1" chapterTitle="Introduction" hasContent={hasContent} onSaved={onSaved} onClose={onClose} /></QueryClientProvider>);
  return { onSaved, onClose };
}
async function ready() { await waitFor(() => expect(screen.getByRole('button', { name: 'Generate Preview' })).toBeEnabled(), { timeout: 5000 }); }
describe('Academic Section Draft Assistant', () => {
  it('includes only enabled references and preserves them and instructions after recoverable generation errors', async () => {
    const user=userEvent.setup(); setup(false); await ready();
    vi.mocked(visualReferenceApi.upload).mockResolvedValue({id:'ref-1',sourceType:'TEMP_UPLOAD',originalFilename:'architecture.png',mimeType:'image/png',analysisStatus:'COMPLETED',contentUrl:'/ref',expiresAt:'2027-01-01'});
    fireEvent.change(screen.getByLabelText('Upload visual reference'),{target:{files:[new File(['image'],'architecture.png',{type:'image/png'})]}});
    await screen.findByText('architecture.png'); await ready();
    await user.type(screen.getByLabelText('Temporary generation instructions'),'Describe visible layers');
    vi.mocked(reportApi.generateSection).mockRejectedValue({message:'Retry generation'});
    await user.click(screen.getByRole('button',{name:'Generate Preview'}));
    await screen.findByText('Retry generation');
    expect(reportApi.generateSection).toHaveBeenLastCalledWith('section-1',expect.objectContaining({visualReferenceIds:['ref-1']}));
    expect(screen.getByLabelText('Temporary generation instructions')).toHaveValue('Describe visible layers');
    expect(screen.getByRole('checkbox',{name:'Use in generation'})).toBeChecked();
    await user.click(screen.getByRole('checkbox',{name:'Use in generation'}));
    await user.click(screen.getByRole('button',{name:'Generate Preview'}));
    await waitFor(()=>expect(reportApi.generateSection).toHaveBeenLastCalledWith('section-1',expect.objectContaining({visualReferenceIds:[]})));
  });
  it('previews without persistence then saves the stored result without a second generation', async () => {
    const user=userEvent.setup(); const { onSaved }=setup(); await ready();
    await user.type(screen.getByLabelText('Temporary generation instructions'), 'Focus on Ghana');
    await user.click(screen.getByRole('button', { name: 'Generate Preview' }));
    expect(await screen.findByLabelText('Generated draft preview')).toHaveTextContent(result.draftText);
    expect(reportApi.generateSection).toHaveBeenCalledWith('section-1', expect.objectContaining({ applyMode:'PREVIEW', instructions:'Focus on Ghana', sourceScope:'NONE', targetNodeId:'section-1' }));
    expect(onSaved).not.toHaveBeenCalled(); expect(reportApi.saveGeneratedPreview).not.toHaveBeenCalled();
    expect(screen.getByRole('dialog')).toBeInTheDocument();
    expect(screen.getByLabelText('Generated draft preview')).not.toHaveTextContent('Citation metadata needs review');
    expect(screen.getByText(/Citation metadata needs review/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name:'Save to Section' }));
    await waitFor(() => expect(onSaved).toHaveBeenCalledTimes(1));
    expect(reportApi.saveGeneratedPreview).toHaveBeenCalledWith('section-1','query-1',5);
    expect(reportApi.generateSection).toHaveBeenCalledTimes(1);
  });
  it('cancel does not write to the section', async () => {
    const user=userEvent.setup();const {onClose,onSaved}=setup();await ready();await user.click(screen.getByRole('button',{name:'Generate Preview'}));
    await screen.findByLabelText('Generated draft preview');await user.click(screen.getByRole('button',{name:'Cancel'}));
    expect(onClose).toHaveBeenCalledOnce();expect(onSaved).not.toHaveBeenCalled();expect(reportApi.saveGeneratedPreview).not.toHaveBeenCalled();
  });
  it('OBJECTIVES shows its project basis and never fetches literature sources', async () => {
    setup();await screen.findByText('Generation Basis');expect(screen.queryByLabelText('Source Retrieval Scope')).toBeNull();
    expect(documentApi.list).not.toHaveBeenCalled();expect(screen.getByText('Approved Problem Statement')).toBeInTheDocument();
  });
  it('LITERATURE_REVIEW sends only selected source IDs', async () => {
    vi.mocked(reportApi.generationCapabilities).mockResolvedValue({ semanticPurpose:'LITERATURE_REVIEW', generationPolicy:'SOURCE_GROUNDED_AI', requiresSourceRetrieval:true, generationBasis:[] });
    const user=userEvent.setup();setup(false);await ready();await user.selectOptions(screen.getByLabelText('Source Retrieval Scope'),'SELECTED_DOCUMENTS');
    expect(screen.getByRole('button',{name:'Generate Preview'})).toBeDisabled();
    await user.click(await screen.findByRole('checkbox',{name:'Agricultural evidence'}));
    await user.click(screen.getByRole('button',{name:'Generate Preview'}));await screen.findByLabelText('Generated draft preview');
    expect(reportApi.generateSection).toHaveBeenCalledWith('section-1',expect.objectContaining({ applyMode:'PREVIEW',sourceScope:'SELECTED_DOCUMENTS',documentIds:['doc-1'] }));
  });
  it('shows the server-resolved proposal document type in generation context', async () => {
    vi.mocked(reportApi.generationCapabilities).mockResolvedValue({ semanticPurpose:'OBJECTIVES', generationPolicy:'PROJECT_DERIVED_AI', requiresSourceRetrieval:false, generationBasis:['Project Brief'], documentType:'PROJECT_PROPOSAL' });
    setup(false); await ready();
    expect(screen.getByText(/PROJECT PROPOSAL/)).toBeInTheDocument();
  });
  it('Generate & Save retains the direct REPLACE workflow', async () => {
    const user=userEvent.setup();const {onSaved}=setup(false);await ready();await user.click(screen.getByRole('button',{name:'Generate & Save'}));
    await waitFor(()=>expect(onSaved).toHaveBeenCalledOnce());expect(reportApi.generateSection).toHaveBeenCalledWith('section-1',expect.objectContaining({applyMode:'REPLACE',sourceScope:'NONE'}));
  });
  it('shows loading and structured errors without closing or saving', async () => {
    let reject!: (e:unknown)=>void;vi.mocked(reportApi.generateSection).mockReturnValue(new Promise((_,r)=>{reject=r;}));
    const user=userEvent.setup();const {onSaved,onClose}=setup(false);await ready();await user.click(screen.getByRole('button',{name:'Generate Preview'}));
    expect(screen.getByRole('button',{name:/Generating preview/})).toBeDisabled();
    reject({code:'AI_UNAVAILABLE',message:'Provider unavailable',requestId:'request-123'});
    expect(await screen.findByRole('alert')).toHaveTextContent('Provider unavailable');
    expect(screen.getByRole('alert')).toHaveTextContent('request-123');
    expect(onSaved).not.toHaveBeenCalled();expect(onClose).not.toHaveBeenCalled();
  });
  const children = [
    { id:'general', sectionNumber:'1.4.1', title:'General Objective', semanticPurpose:'OBJECTIVES', generationPolicy:'PROJECT_DERIVED_AI', hasChildren:false, hasContent:false },
    { id:'specific', sectionNumber:'1.4.2', title:'Specific Objectives', semanticPurpose:'OBJECTIVES', generationPolicy:'PROJECT_DERIVED_AI', hasChildren:false, hasContent:false },
  ];
  function parentCapabilities(extra = {}) {
    vi.mocked(reportApi.generationCapabilities).mockResolvedValue({ semanticPurpose:'OBJECTIVES', generationPolicy:'PROJECT_DERIVED_AI', requiresSourceRetrieval:false,
      generationBasis:['Project Brief'], hierarchyRole:'STRUCTURAL_CONTAINER', children, eligibleSubsectionCount:2, parentIntroductionAllowed:false, revisionNumber:5, ...extra });
  }
  it('parent orchestrates previews and saves each child, without generating or writing a parent blob', async () => {
    parentCapabilities();
    vi.mocked(reportApi.generateSubsections).mockResolvedValue([
      {sectionId:'general', title:'General Objective',expectedRevision:1,draft:{...result,draftText:'To develop a marketplace.',previewQueryId:'general-query'}},
      {sectionId:'specific',title:'Specific Objectives',expectedRevision:2,draft:{...result,draftText:'1. Analyse requirements.\n2. Design and test.',previewQueryId:'specific-query'}},
    ]);
    const user=userEvent.setup(); const {onSaved}=setup(false);
    expect(await screen.findByText('This section contains 2 subsections.')).toBeInTheDocument();
    expect(screen.getByText('1.4.1 General Objective')).toBeInTheDocument();
    expect(screen.queryByRole('button',{name:'Generate Preview'})).toBeNull();expect(screen.queryByRole('button',{name:'Generate & Save'})).toBeNull();
    await user.click(screen.getByRole('button',{name:'Generate Subsections'}));
    expect(await screen.findByLabelText('General Objective draft')).toHaveTextContent('To develop a marketplace.');
    for(const link of screen.getAllByRole('link', {name:'Review Citation Metadata'})) expect(link).toHaveAttribute('href','/app/references');
    expect(reportApi.generateSection).not.toHaveBeenCalled();expect(reportApi.saveGeneratedPreview).not.toHaveBeenCalled();
    await user.click(screen.getByRole('button',{name:'Save Subsections'}));
    await waitFor(()=>expect(onSaved).toHaveBeenCalledOnce());
    expect(reportApi.saveGeneratedPreview).toHaveBeenNthCalledWith(1,'general','general-query',1);
    expect(reportApi.saveGeneratedPreview).toHaveBeenNthCalledWith(2,'specific','specific-query',2);
    expect(reportApi.generateSubsections).toHaveBeenCalledTimes(1);expect(reportApi.generateSection).not.toHaveBeenCalled();
  });
  it('parent introduction is an explicit action allowed by backend hierarchy metadata', async () => {
    parentCapabilities({semanticPurpose:'LITERATURE_REVIEW',generationPolicy:'SOURCE_GROUNDED_AI',requiresSourceRetrieval:true,parentIntroductionAllowed:true});
    const user=userEvent.setup();setup(false);
    await user.click(await screen.findByRole('button',{name:'Generate Parent Introduction'}));
    await user.click(screen.getByRole('button',{name:'Generate Introduction Preview'}));
    await screen.findByLabelText('Generated draft preview');
    expect(reportApi.generateSection).toHaveBeenCalledWith('section-1',expect.objectContaining({applyMode:'PREVIEW',generationType:'PARENT_INTRODUCTION'}));
  });
  it('existing AI objective repair preserves a recovery snapshot and does not generate again', async () => {
    parentCapabilities({objectiveRepairAvailable:true});vi.mocked(reportApi.repairObjectiveHierarchy).mockResolvedValue({recoverySnapshotId:'recovery-1'});
    const user=userEvent.setup();const {onSaved}=setup(true);
    await user.click(await screen.findByRole('button',{name:'Repair Objective Placement'}));
    await waitFor(()=>expect(onSaved).toHaveBeenCalledOnce());
    expect(reportApi.repairObjectiveHierarchy).toHaveBeenCalledWith('section-1',5);expect(reportApi.generateSection).not.toHaveBeenCalled();
  });
  it('preserves edited parent content for review and blocks automatic subsection generation', async () => {
    parentCapabilities({contentReviewMessage:'Existing parent content is preserved. Review it manually.'});setup(true);
    expect(await screen.findByText('Existing parent content is preserved. Review it manually.')).toBeInTheDocument();
    expect(screen.queryByRole('button',{name:'Repair Objective Placement'})).toBeNull();
    expect(screen.getByRole('button',{name:'Generate Subsections'})).toBeDisabled();
  });
  it('keeps successful child previews reviewable when another child fails', async () => {
    parentCapabilities();vi.mocked(reportApi.generateSubsections).mockResolvedValue([
      {sectionId:'general',title:'General Objective',expectedRevision:1,draft:result},
      {sectionId:'specific',title:'Specific Objectives',expectedRevision:1,errorCode:'SUBSECTION_GENERATION_FAILED',errorMessage:'Request request-123'},
    ]);
    const user=userEvent.setup();const {onSaved,onClose}=setup(false);
    await user.click(await screen.findByRole('button',{name:'Generate Subsections'}));
    expect(await screen.findByRole('alert')).toHaveTextContent('request-123');
    await user.click(screen.getByRole('button',{name:'Save Subsections'}));await screen.findByText('Saved to its subsection.');
    expect(reportApi.saveGeneratedPreview).toHaveBeenCalledTimes(1);expect(onSaved).not.toHaveBeenCalled();expect(onClose).not.toHaveBeenCalled();
  });
  it('retries only the failed child through canonical generation and retains its sibling preview', async () => {
    parentCapabilities();vi.mocked(reportApi.generateSubsections).mockResolvedValue([
      {sectionId:'general',title:'General Objective',expectedRevision:1,draft:result},
      {sectionId:'specific',title:'Specific Objectives',expectedRevision:1,errorCode:'AI_PROVIDER_NOT_CONFIGURED',errorMessage:'Temporarily unavailable'},
    ]);
    const user=userEvent.setup();setup(false);
    await user.click(await screen.findByRole('button',{name:'Generate Subsections'}));
    await user.click(await screen.findByRole('button',{name:'Retry Specific Objectives'}));
    await screen.findByLabelText('Specific Objectives draft');
    expect(screen.getByLabelText('General Objective draft')).toBeInTheDocument();
    expect(reportApi.generateSection).toHaveBeenCalledTimes(1);
    expect(reportApi.generateSection).toHaveBeenCalledWith('specific',expect.objectContaining({targetNodeId:'specific',applyMode:'PREVIEW'}));
    expect(reportApi.generateSubsections).toHaveBeenCalledTimes(1);
  });
  it('provides a readable full-width vertically resizable optional instruction field', async () => {
    setup(false);await ready();const field=screen.getByLabelText('Temporary generation instructions');
    expect(field).toHaveStyle({width:'100%',minHeight:'112px',resize:'vertical'});
    expect(field.getAttribute('placeholder')).toContain('objectives');
    expect(field.getAttribute('placeholder')).not.toContain('farmer');
    expect(field).not.toBeRequired();
  });
});

const commandFixture = [
  {command:'/diagram',aliases:['/architecture'],label:'Diagram',description:'Render project concepts',artifactType:'DIAGRAM',executionType:'DIAGRAM',argumentPolicy:'PROJECT_CONTEXT',displayOrder:4,primaryVisible:true,available:true,executionSupported:true},
  {command:'/chart',aliases:[],label:'Chart',description:'Plot numeric values',artifactType:'CHART',executionType:'CHART',argumentPolicy:'NUMERIC_DATA_OR_DATASET',displayOrder:3,primaryVisible:true,available:true,executionSupported:true},
  {command:'/figure',aliases:[],label:'Figure',description:'Captioned diagram',artifactType:'FIGURE',executionType:'DIAGRAM',argumentPolicy:'PROJECT_CONTEXT',displayOrder:7,primaryVisible:false,available:true,executionSupported:true},
];
function assistantCapabilities(purpose='BACKGROUND', helper='Move from the broader subject to the specific project context.') {
  vi.mocked(reportApi.generationCapabilities).mockResolvedValue({semanticPurpose:purpose,generationPolicy:'PROJECT_DERIVED_AI',requiresSourceRetrieval:false,generationBasis:[],supportedCommands:commandFixture,
    guidance:{purpose,title:purpose,helperText:helper,temporarySuggestions:['Keep this section concise.','Explain the project context.']}});
}
describe('live guidance and capability contract',()=>{
  it.each([
    ['BACKGROUND','Move from the broader subject to the specific study context.'],
    ['PROBLEM_STATEMENT','State the specific problem and affected stakeholders.'],
    ['LITERATURE_REVIEW','Synthesise sources by themes and compare findings.'],
    ['FUNCTIONAL_REQUIREMENTS','Describe behaviours organised around users and workflows.'],
    ['NON_FUNCTIONAL_REQUIREMENTS','Describe measurable quality attributes and operational constraints.'],
  ])('uses backend %s guidance only as placeholder',async(purpose,helper)=>{
    assistantCapabilities(purpose,helper);const user=userEvent.setup();setup(false);await ready();
    const input=screen.getByLabelText('Temporary generation instructions');
    expect(input).toHaveAttribute('placeholder',helper);expect(input).toHaveValue('');
    await user.click(screen.getByRole('button',{name:'Generate Preview'}));
    await screen.findByLabelText('Generated draft preview');
    expect(reportApi.generateSection).toHaveBeenCalledWith('section-1',expect.objectContaining({instructions:undefined}));
    expect(reportApi.saveGeneratedPreview).not.toHaveBeenCalled();
  });
  it('shows only current backend commands and inserts at the cursor without executing',async()=>{
    assistantCapabilities();const user=userEvent.setup();setup(false);await ready();
    expect(screen.queryByRole('button',{name:'/cite'})).toBeNull();
    expect(screen.queryByRole('button',{name:'/uml'})).toBeNull();
    const input=screen.getByLabelText('Temporary generation instructions') as HTMLTextAreaElement;
    await user.type(input,'BeforeAfter');input.setSelectionRange(6,6);
    await user.click(screen.getByRole('button',{name:'/diagram'}));
    expect(input).toHaveValue('Before\n/diagram\nAfter');expect(reportApi.generateSection).not.toHaveBeenCalled();
    expect(input.selectionStart).toBe('Before\n/diagram'.length);
    await user.clear(input);await user.click(screen.getByRole('button',{name:'/diagram'}));
    await user.click(screen.getByRole('button',{name:'Generate Preview'}));await screen.findByLabelText('Generated draft preview');
    expect(reportApi.generateSection).toHaveBeenCalledWith('section-1',expect.objectContaining({instructions:'/diagram'}));
  });
  it('does not advertise unavailable or unimplemented capabilities',async()=>{
    assistantCapabilities();const cap=await vi.mocked(reportApi.generationCapabilities).getMockImplementation()!('section-1');
    vi.mocked(reportApi.generationCapabilities).mockResolvedValue({...cap,supportedCommands:commandFixture.map(c=>({...c,available:false}))});
    setup(false);await ready();expect(screen.queryByRole('button',{name:'/diagram'})).toBeNull();
  });
  it('prevalidates bare chart and unknown commands without sending a request',async()=>{
    assistantCapabilities();const user=userEvent.setup();setup(false);await ready();
    await user.click(screen.getByRole('button',{name:'/chart'}));expect(screen.getByRole('alert')).toHaveTextContent('numeric values');
    expect(screen.getByRole('button',{name:'Generate Preview'})).toBeDisabled();
    const input=screen.getByLabelText('Temporary generation instructions');await user.clear(input);await user.type(input,'/unknown');
    expect(screen.getByRole('alert')).toHaveTextContent('not available');expect(reportApi.generateSection).not.toHaveBeenCalled();
  });
  it('keeps suggestions in a keyboard accessible dropdown and prevents duplicate insertion',async()=>{
    assistantCapabilities();const user=userEvent.setup();setup(false);await ready();
    expect(screen.queryByRole('menuitem',{name:'Keep this section concise.'})).toBeNull();
    await user.click(screen.getByRole('button',{name:/Suggestions/}));
    expect(await screen.findByRole('menu',{name:'Suggestions'})).toHaveClass('instruction-menu');
    await user.click(screen.getByRole('menuitem',{name:'Keep this section concise.'}));
    expect(screen.getByLabelText('Temporary generation instructions')).toHaveValue('Keep this section concise.');
    await user.click(screen.getByRole('button',{name:/Suggestions/}));expect(screen.getByRole('menuitem',{name:'Keep this section concise.'})).toHaveAttribute('data-disabled');
    await user.keyboard('{Escape}');expect(screen.getByRole('dialog')).toBeInTheDocument();
    expect(reportApi.generateSection).not.toHaveBeenCalled();
  });
  it('opens an independent More commands menu and supports keyboard selection',async()=>{
    assistantCapabilities();const user=userEvent.setup();setup(false);await ready();
    await user.click(screen.getByRole('button',{name:/More commands/}));
    expect(await screen.findByRole('menu',{name:'More commands'})).toHaveClass('instruction-menu');
    await user.keyboard('{ArrowDown}{Enter}');
    await waitFor(()=>expect(screen.getByLabelText('Temporary generation instructions')).toHaveValue('/figure'));
    expect(reportApi.generateSection).not.toHaveBeenCalled();
  });
  it('preserves instructions after a recoverable structured command error',async()=>{
    assistantCapabilities();vi.mocked(reportApi.generateSection).mockRejectedValue({code:'UNKNOWN_GENERATION_COMMAND',message:'Unsupported',requestId:'diagnostic-1'});
    const user=userEvent.setup();setup(false);await ready();await user.click(screen.getByRole('button',{name:'/diagram'}));
    await user.click(screen.getByRole('button',{name:'Generate Preview'}));
    expect(await screen.findByRole('alert')).toHaveTextContent('Choose a command');
    expect(screen.getByLabelText('Temporary generation instructions')).toHaveValue('/diagram');
    expect(screen.getByRole('button',{name:'Generate Preview'})).toBeEnabled();
  });
});

describe('guidance target changes',()=>{
  it('changes helper with a nested target and never uses the placeholder as state',()=>{
    const onChange=vi.fn();const view=render(<TemporaryGenerationInstructions value="" onChange={onChange} sectionPurpose="BACKGROUND" />);
    const input=screen.getByRole('textbox',{name:'Temporary generation instructions'});expect(input.getAttribute('placeholder')).toContain('broader subject');
    view.rerender(<TemporaryGenerationInstructions value="" onChange={onChange} sectionPurpose="LITERATURE_REVIEW" />);
    expect(input.getAttribute('placeholder')).toContain('themes');expect(input).toHaveValue('');expect(onChange).not.toHaveBeenCalled();
    view.rerender(<TemporaryGenerationInstructions value="" onChange={onChange} />);
    expect(input.getAttribute('placeholder')).toContain('selected section and template');expect(input.getAttribute('placeholder')).not.toContain('Section Drafting');
  });
});
