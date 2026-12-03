import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { ReportRichEditor } from './ReportRichEditor';

function docJson(text: string) {
  return JSON.stringify({
    type: 'doc',
    content: [
      {
        type: 'paragraph',
        content: [{ type: 'text', text }],
      },
    ],
  });
}

describe('ReportRichEditor hydration', () => {
  afterEach(() => {
    vi.useRealTimers();
  });

  it('hydrates content that arrives after editor initialization', async () => {
    const { rerender } = render(
      <ReportRichEditor contentJson="" hydrationKey="version-loading" isLoading readOnly />
    );

    rerender(
      <ReportRichEditor contentJson={docJson('Loaded complete final document body')} hydrationKey="version-1" readOnly />
    );

    expect(await screen.findByText('Loaded complete final document body')).toBeInTheDocument();
  });

  it('does not autosave the empty loading document before hydration', async () => {
    const onSave = vi.fn();
    const { rerender } = render(
      <ReportRichEditor contentJson="" hydrationKey="version-loading" isLoading onSave={onSave} />
    );

    await new Promise((resolve) => setTimeout(resolve, 1500));
    expect(onSave).not.toHaveBeenCalled();

    rerender(
      <ReportRichEditor contentJson={docJson('Hydrated non-empty final document')} hydrationKey="version-1" onSave={onSave} />
    );

    await waitFor(() => expect(screen.getByText('Hydrated non-empty final document')).toBeInTheDocument());
    await new Promise((resolve) => setTimeout(resolve, 1500));
    expect(onSave).not.toHaveBeenCalled();
  });

  it('stores inserted page breaks as structural editor nodes', async () => {
    const onSave = vi.fn().mockResolvedValue(undefined);

    render(
      <ReportRichEditor contentJson={docJson('Chapter one text')} hydrationKey="version-1" onSave={onSave} />
    );

    fireEvent.click(await screen.findByRole('button', { name: /insert page break/i }));
    fireEvent.click(screen.getByRole('button', { name: /^save$/i }));

    await waitFor(() => expect(onSave).toHaveBeenCalled());
    const payload = onSave.mock.calls.at(-1)?.[0];
    expect(JSON.parse(payload.contentJson).content.some((node: { type: string }) => node.type === 'pageBreak')).toBe(true);
  });

  it('keeps inserted page breaks structural without rendering a visible separator label', async () => {
    const { container } = render(
      <ReportRichEditor contentJson={docJson('Chapter one text')} hydrationKey="version-1" />
    );

    fireEvent.click(await screen.findByRole('button', { name: /insert page break/i }));

    const pageBreak = container.querySelector<HTMLElement>('.report-page-break');
    expect(pageBreak).toBeInTheDocument();
    expect(pageBreak?.querySelector('span')).not.toBeInTheDocument();
    expect(pageBreak?.textContent).toBe('');
  });

  it('hydrates canonical structural breaks unchanged in the final editor and A4 preview', async () => {
    const contentJson=JSON.stringify({type:'doc',content:[
      {type:'paragraph',content:[{type:'text',text:'Institutional title page'}]},
      {type:'pageBreak'},
      {type:'heading',attrs:{level:1},content:[{type:'text',text:'Table of Contents'}]},
      {type:'paragraph',content:[{type:'text',text:'Chapter entries flow together'}]},
      {type:'pageBreak'},
      {type:'heading',attrs:{level:1},content:[{type:'text',text:'CHAPTER TWO — LITERATURE REVIEW'}]},
      {type:'heading',attrs:{level:2},content:[{type:'text',text:'2.1 Digital agriculture'}]},
      {type:'paragraph',content:[{type:'text',text:'Body content flows normally'}]},
    ]});
    const save=vi.fn().mockResolvedValue(undefined);
    const {container,rerender}=render(<ReportRichEditor contentJson={contentJson} hydrationKey="compiled-pages" onSave={save} />);
    await screen.findByText('Institutional title page');
    expect(container.querySelectorAll('.report-page-break')).toHaveLength(2);
    expect(container.querySelectorAll('.chapter-soft-break')).toHaveLength(0);
    fireEvent.click(screen.getByRole('button',{name:/^save$/i}));
    await waitFor(()=>expect(save).toHaveBeenCalled());
    const saved=JSON.parse(save.mock.calls.at(-1)?.[0].contentJson);
    expect(saved.content.map((node:{type:string})=>node.type)).toEqual(JSON.parse(contentJson).content.map((node:{type:string})=>node.type));
    rerender(<ReportRichEditor contentJson={contentJson} hydrationKey="compiled-preview" readOnly />);
    await screen.findByText('Body content flows normally');
    expect(container.querySelectorAll('.report-page-break')).toHaveLength(2);
  });

  it('repaginates canonical breaks when a compiled preview arrives asynchronously without autosaving', async () => {
    const save=vi.fn();
    const {container,rerender}=render(<ReportRichEditor contentJson="" hydrationKey="preview-loading" isLoading readOnly onSave={save} />);
    await act(async()=>new Promise<void>(resolve=>window.requestAnimationFrame(()=>resolve())));
    expect(container.querySelectorAll('.document-pages-layer .document-page')).toHaveLength(1);
    const contentJson=JSON.stringify({type:'doc',content:[
      {type:'paragraph',content:[{type:'text',text:'Title content'}]}, {type:'pageBreak'},
      {type:'heading',attrs:{level:1},content:[{type:'text',text:'Table of Contents'}]}, {type:'pageBreak'},
      {type:'heading',attrs:{level:1},content:[{type:'text',text:'CHAPTER ONE — INTRODUCTION'}]},
    ]});
    rerender(<ReportRichEditor contentJson={contentJson} hydrationKey="compiled-preview-ready" readOnly onSave={save} />);
    await waitFor(()=>expect(container.querySelectorAll('.document-pages-layer .document-page')).toHaveLength(3));
    expect(save).not.toHaveBeenCalled();
  });

  it('renders clean centered A4 pages without navigation or artificial page numbers', async () => {
    const { container } = render(
      <ReportRichEditor contentJson={docJson('Paginated editor body')} hydrationKey="version-1" />
    );

    expect(await screen.findByRole('toolbar', { name: /document formatting toolbar/i })).toBeInTheDocument();
    expect(container.querySelector('.document-ruler')).toBeInTheDocument();
    const page = container.querySelector<HTMLElement>('.document-page');
    expect(page).toBeInTheDocument();
    expect(container.querySelector('.document-pages-layer')).toBeInTheDocument();
    expect(container.querySelector('.editable-page-layer')).toBeInTheDocument();
    expect(container.querySelector('.document-navigation-pane')).not.toBeInTheDocument();
    expect(screen.queryByText(/Page 1 of/i)).not.toBeInTheDocument();
    expect(screen.queryByText(/^Page 1$/i)).not.toBeInTheDocument();
  });

  it('uses true A4 CSS dimensions and visible page gaps', async () => {
    const { container } = render(
      <ReportRichEditor contentJson={docJson('A4 geometry')} hydrationKey="version-1" />
    );

    await screen.findByText('A4 geometry');
    const shell = container.querySelector<HTMLElement>('.word-processor-shell');
    expect(shell).toHaveStyle({
      '--wp-page-width': '210mm',
      '--wp-page-height': '297mm',
      '--wp-page-gap': '28px',
    });
    const scale = container.querySelector<HTMLElement>('.paginated-editor-scale');
    expect(scale?.style.width).toBe('210mm');
  });

  it('stores inserted section breaks as structural editor nodes', async () => {
    const onSave = vi.fn().mockResolvedValue(undefined);

    render(
      <ReportRichEditor contentJson={docJson('Front matter')} hydrationKey="version-1" onSave={onSave} />
    );

    fireEvent.click(await screen.findByRole('button', { name: /insert section break/i }));
    fireEvent.click(screen.getByRole('button', { name: /^save$/i }));

    await waitFor(() => expect(onSave).toHaveBeenCalled());
    const payload = onSave.mock.calls.at(-1)?.[0];
    expect(JSON.parse(payload.contentJson).content.some((node: { type: string }) => node.type === 'sectionBreak')).toBe(true);
  });

  it('shows the active template formatting profile', async () => {
    render(
      <ReportRichEditor
        contentJson={docJson('Template profile text')}
        hydrationKey="version-1"
        formattingProfile={{
          margins: { top: '25mm', bottom: '25mm', left: '35mm', right: '25mm' },
          fontFamily: 'Georgia',
          bodyFontSize: '11pt',
          lineSpacing: '2',
          chapterBreak: 'NEW_PAGE',
          pageNumbering: 'FRONT_ROMAN_MAIN_ARABIC',
        }}
      />
    );

    fireEvent.click(await screen.findByRole('button', { name: /template style/i }));

    const profile = screen.getByRole('region', { name: /current document formatting profile/i });
    expect(profile).toHaveTextContent('Georgia');
    expect(profile).toHaveTextContent('NEW_PAGE');
    expect(profile).toHaveTextContent('FRONT_ROMAN_MAIN_ARABIC');
  });

  it('prevents browser save and performs manual save with Ctrl+S', async () => {
    const onSave = vi.fn().mockResolvedValue(undefined);

    render(
      <ReportRichEditor contentJson={docJson('Manual save text')} hydrationKey="version-1" onSave={onSave} />
    );

    const editor = await screen.findByText('Manual save text');
    const event = new KeyboardEvent('keydown', { key: 's', ctrlKey: true, bubbles: true, cancelable: true });
    editor.dispatchEvent(event);

    await waitFor(() => expect(onSave).toHaveBeenCalled());
    expect(event.defaultPrevented).toBe(true);
  });
});
