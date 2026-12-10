import { StrictMode } from 'react';
import { cleanup, render, screen } from '@testing-library/react';
import { afterEach, expect, it } from 'vitest';
import { GeneratedSectionPreview } from './GeneratedSectionPreview';
import type { GeneratedDraftResponse } from '../../types/api';
afterEach(cleanup);
it('mounts and reopens a lazy structured preview without accessing an unmounted editor view',async()=>{
  const draft: GeneratedDraftResponse={draftText:'Preview body',sourceIds:[],citations:[],safetyPolicy:'PREVIEW',savedAt:'2026-12-10T00:00:00Z',draftContentJson:JSON.stringify({type:'doc',content:[{type:'paragraph',content:[{type:'text',text:'Structured artifact preview body'}]}]})};
  const first=render(<StrictMode><GeneratedSectionPreview draft={draft} label="Section preview" /></StrictMode>);
  expect(await screen.findByText('Structured artifact preview body', {}, { timeout: 5000 })).toBeInTheDocument();
  first.unmount();
  render(<StrictMode><GeneratedSectionPreview draft={draft} label="Reopened preview" /></StrictMode>);
  expect(await screen.findByText('Structured artifact preview body', {}, { timeout: 5000 })).toBeInTheDocument();
});
