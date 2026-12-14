import { useId, useLayoutEffect, useRef, useState } from 'react';
import * as DropdownMenu from '@radix-ui/react-dropdown-menu';
import { Button } from '../../components/ui';
import { filterCommands, getAllCommands, type AcademicCommandDefinition } from './AcademicCommandRegistry';
import { getSemanticPurposeGuidance } from './AcademicSectionGuidance';
import type { SectionGuidance } from '../../types/api';

export interface TemporaryGenerationInstructionsProps {
  visualReferences?: React.ReactNode;
  value: string; onChange: (value: string) => void; sectionPurpose?: string;
  guidance?: SectionGuidance; commands?: AcademicCommandDefinition[]; disabled?: boolean;
}
function InstructionMenu({ label, children, disabled, focusTarget }: { label: string; children: React.ReactNode; disabled?: boolean; focusTarget?: { current: HTMLTextAreaElement | null } }) {
  return <DropdownMenu.Root modal={false}>
    <DropdownMenu.Trigger asChild><Button type="button" variant="secondary" disabled={disabled} className="instruction-menu-trigger">{label} <span aria-hidden="true">{'\u25be'}</span></Button></DropdownMenu.Trigger>
    <DropdownMenu.Portal>
      <DropdownMenu.Content className="instruction-menu" aria-label={label} sideOffset={6} collisionPadding={12} loop
        onCloseAutoFocus={e=>{if(focusTarget?.current===document.activeElement)e.preventDefault();}}
        onMouseDown={e => e.stopPropagation()} onKeyDown={e => { if(e.key==='Escape')e.stopPropagation(); }}>
        {children}
      </DropdownMenu.Content>
    </DropdownMenu.Portal>
  </DropdownMenu.Root>;
}
export function TemporaryGenerationInstructions({ value, onChange, sectionPurpose, guidance, commands=[], disabled, visualReferences }: TemporaryGenerationInstructionsProps) {
  const input=useRef<HTMLTextAreaElement>(null);
  const pendingSelection=useRef<{ value: string; position: number } | null>(null);
  const id=useId();
  const [autocomplete,setAutocomplete]=useState(false);
  const [query,setQuery]=useState('');
  const [active,setActive]=useState(0);
  const fallback=getSemanticPurposeGuidance(sectionPurpose);
  const supported=getAllCommands(commands);
  const filtered=filterCommands(commands,query);
  const suggestions=guidance?.temporarySuggestions ?? fallback.suggestionChips ?? [];
  useLayoutEffect(()=>{
    const selection=pendingSelection.current;
    if(selection?.value!==value)return;
    pendingSelection.current=null;
    input.current?.focus();
    input.current?.setSelectionRange(selection.position,selection.position);
  },[value]);
  const commitInsertion=(next: string,position: number)=>{
    if(next===value){pendingSelection.current=null;input.current?.focus();input.current?.setSelectionRange(position,position);}
    else {pendingSelection.current={value:next,position};onChange(next);}
  };
  const insert=(command: string) => {
    const field=input.current;
    const pos=field?.selectionStart ?? value.length;
    const before=value.slice(0,pos), after=value.slice(field?.selectionEnd ?? pos);
    const partial=before.match(/(?:^|\n)\s*\/[a-z]*$/i);
    const preceding=partial ? before.slice(0,partial.index)+(partial[0].startsWith('\n')?'\n':'') : before;
    const prefix=preceding && !preceding.endsWith('\n') ? `${preceding}\n` : preceding;
    const next=`${prefix}${command}${after ? `\n${after}` : ''}`;
    commitInsertion(next,prefix.length+command.length);setAutocomplete(false);
  };
  const addSuggestion=(text: string) => {
    if(value.split(/\r?\n/).some(line => line.trim().toLowerCase()===text.trim().toLowerCase()))return;
    const next=value.trim() ? `${value.trimEnd()}\n${text}` : text;
    commitInsertion(next,next.length);
  };
  return <section className="generation-instructions" aria-label="Generation guidance">
    <div className="instruction-heading"><label htmlFor={id}>Temporary generation instructions <span className="muted">(current generation only)</span></label>
      <InstructionMenu label="Suggestions" disabled={disabled} focusTarget={input}>
        {suggestions.map(text => <DropdownMenu.Item key={text} className="instruction-menu-item" disabled={value.split(/\r?\n/).some(line=>line.trim().toLowerCase()===text.trim().toLowerCase())} onSelect={()=>addSuggestion(text)}>{text}</DropdownMenu.Item>)}
      </InstructionMenu>
    </div>
    <div className="instruction-input-wrap">
      <textarea id={id} ref={input} aria-label="Temporary generation instructions" value={value} disabled={disabled}
        placeholder={[guidance?.helperText ?? fallback.faintHelperText,guidance?.proposalGuidance].filter(Boolean).join(' ')} rows={4}
        aria-controls={autocomplete?`${id}-commands`:undefined} aria-expanded={autocomplete} aria-activedescendant={autocomplete && filtered[active]?`${id}-${active}`:undefined}
        style={{width:'100%',minHeight:'112px',resize:'vertical'}}
        onChange={e=>{onChange(e.target.value); const match=e.target.value.slice(0,e.target.selectionStart).match(/(?:^|\n)\s*(\/[a-z]*)$/i);setAutocomplete(Boolean(match));setQuery(match?.[1]??'');setActive(0);}}
        onKeyDown={e=>{
          if(!autocomplete)return;
          if(e.key==='Escape'){e.stopPropagation();setAutocomplete(false);}
          if(e.key==='Tab')setAutocomplete(false);
          if(!filtered.length)return;
          if(e.key==='ArrowDown'||e.key==='ArrowUp'){e.preventDefault();setActive(i=>(i+(e.key==='ArrowDown'?1:-1)+filtered.length)%filtered.length);}
          if(e.key==='Enter'){e.preventDefault();insert(filtered[active].command);}
        }} />
      {autocomplete && filtered.length>0 && <ul className="instruction-autocomplete" id={`${id}-commands`} role="listbox" aria-label="Slash command suggestions">
        {filtered.map((command,index)=><li key={command.command} id={`${id}-${index}`} role="option" aria-selected={index===active} onMouseDown={e=>e.preventDefault()} onClick={()=>insert(command.command)}>{command.command} / {command.label}</li>)}
      </ul>}
    </div>
    {visualReferences}
    <div className="instruction-quick-insert" aria-label="Quick insert">
      <span className="muted">Quick insert</span>
      {supported.filter(c=>c.primaryVisible).map(c=><Button key={c.command} type="button" variant="secondary" disabled={disabled} title={c.description} onClick={()=>insert(c.command)}>{c.command}</Button>)}
      {supported.some(c=>!c.primaryVisible) && <InstructionMenu label="More commands" disabled={disabled} focusTarget={input}>
        {supported.filter(c=>!c.primaryVisible).map(c=><DropdownMenu.Item key={c.command} className="instruction-menu-item" onSelect={()=>insert(c.command)}>
          <span><strong>{c.command}</strong> / {c.label}</span><small>{c.description}</small>
        </DropdownMenu.Item>)}
      </InstructionMenu>}
    </div>
  </section>;
}
