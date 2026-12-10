import { useState } from 'react';
import type { SectionStructureResponse } from '../../types/api';

type Node = SectionStructureResponse;
interface Props {
  nodes: Node[]; parentId: string; selectedId: string; disabled: boolean;
  onSelect: (node: Node) => void; onRename: (node: Node) => void;
  onAdd: (node: Node) => void; onDelete: (node: Node) => void;
  onMove: (nodes: Node[], index: number, direction: 'up' | 'down', parentId: string) => void;
  onReorder: (nodes: Node[], from: number, to: number, parentId: string) => void;
}
/** The same structural relationship drives navigation at every depth. */
export function NestedSectionTree(props: Props) {
  const [dragged, setDragged] = useState<number | null>(null);
  return <div style={{ display: 'grid', gap: 2, paddingLeft: 14, borderLeft: '1px solid var(--border)' }}>
    {props.nodes.map((node, index) => {
      const title = node.heading || node.title || 'Untitled Section';
      return <div key={node.id}>
        <div draggable={!props.disabled} onDragStart={e => { e.stopPropagation(); setDragged(index); e.dataTransfer.setData('text/plain', `${props.parentId}:${index}`); }}
          onDragEnd={() => setDragged(null)} onDragOver={e => { if(dragged !== null) { e.preventDefault(); e.stopPropagation(); } }}
          onDrop={e => { e.stopPropagation(); if(dragged !== null) { e.preventDefault(); props.onReorder(props.nodes, dragged, index, props.parentId); setDragged(null); } }}
          style={{ display: 'flex', alignItems: 'center', gap: 4, padding: '4px 6px', background: props.selectedId === node.id ? 'var(--surface-hover)' : undefined }}>
          <button type="button" aria-current={props.selectedId === node.id ? 'true' : undefined} onClick={() => props.onSelect(node)} style={{ flex: 1, minWidth: 0, textAlign: 'left', background: 'none', border: 0, color: 'inherit', cursor: 'pointer' }}>{node.sectionNumber} {title}</button>
          <button type="button" aria-label={`Move ${title} up`} disabled={props.disabled || index === 0} onClick={() => props.onMove(props.nodes, index, 'up', props.parentId)}>&#8593;</button>
          <button type="button" aria-label={`Move ${title} down`} disabled={props.disabled || index === props.nodes.length - 1} onClick={() => props.onMove(props.nodes, index, 'down', props.parentId)}>&#8595;</button>
          <button type="button" aria-label={`Rename ${title}`} onClick={() => props.onRename(node)}>&#9998;</button>
          <button type="button" aria-label={`Add subsection to ${title}`} onClick={() => props.onAdd(node)}>+</button>
          <button type="button" aria-label={`Delete ${title}`} disabled={node.required || props.disabled} onClick={() => props.onDelete(node)}>×</button>
        </div>
        {!!node.subsections?.length && <NestedSectionTree {...props} nodes={node.subsections} parentId={node.id} />}
      </div>;
    })}
  </div>;
}
