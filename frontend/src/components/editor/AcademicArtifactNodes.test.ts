import { afterEach, expect, it } from 'vitest';
import { Editor } from '@tiptap/core';
import StarterKit from '@tiptap/starter-kit';
import TableRow from '@tiptap/extension-table-row';
import TableCell from '@tiptap/extension-table-cell';
import TableHeader from '@tiptap/extension-table-header';
import { AcademicTable, ArtifactCaptionNode, CitationNode, FigureNode } from './ReportRichEditor';
const editors: Editor[] = [];
afterEach(() => { editors.forEach(editor => editor.destroy());editors.length = 0; });
it('shows a refreshed citation label even when an earlier cluster marker survives editing', () => {
  const editor=new Editor({extensions:[StarterKit,CitationNode],content:{type:'doc',content:[{type:'paragraph',content:[{type:'citation',attrs:{referenceId:'reference-id',label:'(Mensah, 2024)',clusterMember:true}}]}]}});editors.push(editor);
  expect(editor.getHTML()).toContain('(Mensah, 2024)');expect(editor.getHTML()).not.toContain('display: none');
});
it('preserves editable table cells, captions, chart data, provenance and reference bindings through canonical editing', () => {
  const content = { type: 'doc', content: [
    { type: 'caption', attrs: { captionFor: 'table-id' }, content: [{ type: 'text', text: 'Table: Supplied methods' }] },
    { type: 'table', attrs: { evidenceId: 'table-id', caption: 'Supplied methods', provenance: { source: 'PROJECT_FACTS' } }, content: [{ type: 'tableRow', content: [{ type: 'tableCell', content: [{ type: 'paragraph', content: [{ type: 'text', text: 'Editable value' }, { type: 'citation', attrs: { referenceId: 'reference-id', label: '(Mensah, 2024)' } }] }] }] }] },
    { type: 'figure', attrs: { evidenceId: 'chart-id', figureId: 'chart-id', artifactType: 'CHART', src: 'data:image/png;base64,cG5n', caption: 'Supplied responses', provenance: { source: 'USER_SUPPLIED_NUMERIC_VALUES', values: [12, 8] }, structuredDefinition: '{"values":[12,8]}' } },
  ] };
  const editor = new Editor({ extensions: [StarterKit, AcademicTable, TableRow, TableHeader, TableCell, ArtifactCaptionNode, CitationNode, FigureNode], content });editors.push(editor);
  const saved = editor.getJSON();
  expect(saved.content?.[0]).toMatchObject(content.content[0]);
  expect(saved.content?.[1]).toMatchObject({ type: 'table', attrs: { evidenceId: 'table-id', provenance: { source: 'PROJECT_FACTS' } } });
  expect(saved.content?.[2]).toMatchObject({ type: 'figure', attrs: { artifactType: 'CHART', provenance: { values: [12, 8] } } });
  editor.commands.setContent(saved);
  expect(JSON.stringify(editor.getJSON())).toContain('reference-id');
  expect(editor.getHTML()).toContain('Supplied responses');
});
