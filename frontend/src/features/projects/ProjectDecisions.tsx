import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { projectApi } from '../../api/endpoints';
import { Button } from '../../components/ui';
export function ProjectDecisions({ projectId }: { projectId: string }) {
  return <DecisionEditor key={projectId} projectId={projectId}/>;
}
function DecisionEditor({projectId}:{projectId:string}) {
  const [open,setOpen]=useState(false);const[label,setLabel]=useState('');const[value,setValue]=useState('');const client=useQueryClient();
  const query=useQuery({queryKey:['project-decisions',projectId],queryFn:()=>projectApi.decisions(projectId),enabled:open&&!!projectId});
  const refresh=()=>{void client.invalidateQueries({queryKey:['project-decisions',projectId]});void client.invalidateQueries({queryKey:['academic-context',projectId]});void client.invalidateQueries({queryKey:['report-quality']});};
  const save=useMutation({mutationFn:()=>projectApi.createDecision(projectId,{label:label.trim(),value:value.trim(),origin:'USER_APPROVED'}),onSuccess:()=>{setLabel('');setValue('');refresh();}});
  const review=useMutation({mutationFn:({id,approve}:{id:string;approve:boolean})=>projectApi.reviewDecision(projectId,id,approve),onSuccess:refresh});
  return <details open={open} onToggle={e=>setOpen(e.currentTarget.open)}>
    <summary>Project Decisions and Approvals</summary>
    <p className="muted">Approve project choices here. Suggestions and template requirements stay unapproved until you accept them. Changes affect future generation and do not rewrite saved sections.</p>
    {query.isFetching&&<p>Loading decisions…</p>}{query.error&&<p role="alert">Project decisions could not be loaded.</p>}
    {query.data?.filter(d=>!['REJECTED','SUPERSEDED'].includes(d.status)).map(d=><div key={d.id} className="card" style={{padding:12,marginBottom:10,overflowWrap:'anywhere'}}><strong>{d.label}: {d.value}</strong><p>{d.status==='APPROVED'?'User approved':`Needs approval · ${d.origin.replaceAll('_',' ')}`}</p><div className="toolbar" style={{flexWrap:'wrap'}}>{d.status==='PROPOSED'&&<Button type="button" disabled={review.isPending} onClick={()=>review.mutate({id:d.id,approve:true})}>Approve Decision</Button>}<Button type="button" variant="secondary" onClick={()=>{setLabel(d.label);setValue(d.value);}}>Edit Decision</Button><Button type="button" variant="secondary" disabled={review.isPending} onClick={()=>review.mutate({id:d.id,approve:false})}>{d.status==='APPROVED'?'Withdraw Approval':'Reject Suggestion'}</Button></div></div>)}
    {query.data?.length===0&&<p>No decisions recorded. Saved Project Brief details remain available.</p>}
    <label>Decision Title<input className="input" maxLength={120} value={label} onChange={e=>setLabel(e.target.value)} style={{width:'100%'}}/></label>
    <label>Decision Value<textarea className="textarea" maxLength={5000} rows={3} value={value} onChange={e=>setValue(e.target.value)} style={{width:'100%'}}/></label>
    <Button type="button" disabled={!label.trim()||!value.trim()||save.isPending} onClick={()=>save.mutate()}>{save.isPending?'Saving…':'Save Approved Decision'}</Button>
    {(save.error||review.error)&&<p role="alert">{(save.error||review.error) instanceof Error?((save.error||review.error) as Error).message:'The decision could not be saved.'}</p>}
  </details>;
}
