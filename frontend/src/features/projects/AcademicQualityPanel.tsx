import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { reportApi } from '../../api/endpoints';
import { Button, Modal } from '../../components/ui';
import { paths } from '../../routes/paths';
import type { AcademicQualityFinding } from '../../types/academic';

export function AcademicQualityPanel({ reportId, onEdit }: { reportId: string; onEdit?: (id: string, code: string) => boolean }) {
  const client = useQueryClient();
  const [open, setOpen] = useState(false);
  const [review, setReview] = useState<AcademicQualityFinding | null>(null);
  const query = useQuery({ queryKey: ['report-quality', reportId], queryFn: () => reportApi.academicQuality(reportId), enabled: !!reportId && open });
  const decision = useMutation({ mutationFn: ({ issue, action }: { issue: AcademicQualityFinding; action: string }) => reportApi.reviewAcademicQuality(reportId, { issueKey: issue.key, fingerprint: query.data!.fingerprint, action }),
    onSuccess: data => { client.setQueryData(['report-quality', reportId], data); void client.invalidateQueries({ queryKey: ['report-validation', reportId] }); } });
  const go = (issue: AcademicQualityFinding) => { if (!onEdit?.(issue.artifactId, issue.code)) setReview(issue); };
  return <details className="academic-quality-panel" open={open} onToggle={e => setOpen(e.currentTarget.open)}>
    <summary>Academic Quality Review</summary>
    <p className="muted">Review alignment, evidence, duplication, context and template requirements. Checks preserve your document; they do not rewrite approved work.</p>
    <Button type="button" variant="secondary" disabled={query.isFetching} onClick={() => { if (open) void query.refetch(); else setOpen(true); }}>{query.isFetching ? 'Checking quality…' : 'Check Academic Quality'}</Button>
    {query.error && <p role="alert">{query.error instanceof Error ? query.error.message : 'Quality checks are unavailable. Retry before finalization.'}</p>}
    {query.data && <>
      <p>Policy: {query.data.policy.replaceAll('_', ' ')} · Document: {query.data.documentType.replaceAll('_', ' ')}</p>
      <p className="muted">{query.data.documentType.includes('PROPOSAL') ? 'Use proposed/planned language. Completed work requires separate preliminary evidence and clear attribution.' : query.data.policy === 'COURSEWORK' ? 'Follow the assignment and evidence requirements. A full research project is not required unless the template calls for one.' : 'Completed-work claims require actual project records. Declared plans and literature do not verify execution.'}</p>
      {!!query.data.mappings?.length && <details><summary>Objective / Question Mappings</summary><p className="muted">One objective may support multiple questions. Suggested matches need researcher review and do not change saved links.</p><dl>{query.data.mappings.map(mapping => <div key={mapping.id}><dt><strong>{mapping.text}</strong></dt><dd>{mapping.questions.length ? <ul>{mapping.questions.map(question => <li key={question.id}>{question.text} <small>({question.basis === 'EXPLICIT_LINK' ? 'Saved link' : 'Suggested match'})</small></li>)}</ul> : 'No clearly mapped question.'}</dd></div>)}</dl></details>}
      {!!query.data.completeness?.length&&<details><summary>Methodology and Schedule Completeness</summary>{query.data.completeness.map(item=><div key={`${item.sectionId}-${item.kind}`}><strong>{item.kind.replaceAll('_',' ')}: {item.status.replaceAll('_',' ')}</strong>{item.missingItems.length>0&&<ul>{item.missingItems.map(missing=><li key={missing}>{missing}</li>)}</ul>}</div>)}</details>}
      {!!query.data.claimSupport?.length&&<details><summary>Claim and Source Support</summary><p className="muted">Passage matching is advisory. Review the actual wording and context; topical similarity alone does not establish support.</p>{query.data.claimSupport.map((item,index)=><div key={`${item.sectionId}-${item.referenceId}-${index}`}><strong>{item.status.replaceAll('_',' ')}</strong><p>{item.reason}</p><blockquote style={{whiteSpace:'pre-wrap',overflowWrap:'anywhere'}}>{item.claim||'Claim text needs review.'}</blockquote><details><summary>Bound Source Passage</summary><p style={{whiteSpace:'pre-wrap',overflowWrap:'anywhere'}}>{item.evidence||'No passage was bound.'}</p></details></div>)}</details>}
      {query.data.findings.length === 0 && <p role="status">No issues detected by the current checks. Researcher review is still required.</p>}
      {query.data.findings.map(issue => <div key={issue.key} className={`alert ${issue.ignored ? 'info' : issue.severity === 'ERROR' ? 'danger' : 'warning'}`}>
        <strong>{issue.code.replaceAll('_', ' ')}</strong>{issue.ignored && <span> · Ignored for this document/context version</span>}
        <p>{issue.message}</p>
        <div className="toolbar" style={{ flexWrap: 'wrap' }}>
          <Button type="button" variant="secondary" onClick={() => go(issue)}>Review</Button>
          <Button type="button" variant="secondary" onClick={() => go(issue)}>Edit</Button>
          {issue.severity === 'WARNING' && <Button type="button" variant="secondary" disabled={decision.isPending} onClick={() => decision.mutate({ issue, action: issue.ignored ? 'REOPEN' : 'IGNORE' })}>{issue.ignored ? 'Reopen' : 'Ignore for This Version'}</Button>}
        </div>
      </div>)}
    </>}
    {decision.error && <p role="alert">{decision.error instanceof Error ? decision.error.message : 'The review could not be saved.'}</p>}
    <Modal open={!!review} title="Review Academic Quality Finding" onClose={() => setReview(null)}>
      <p>{review?.message}</p>
      <p>Review the relevant source information or edit the section. Skilite has preserved your content.</p>
      <a href={/REFERENCE|CITATION|BIBLIOGRAPHY|SOURCE_RELEVANCE/.test(review?.code || '') ? paths.references : paths.research} target="_blank" rel="noopener noreferrer">{/REFERENCE|CITATION|BIBLIOGRAPHY|SOURCE_RELEVANCE/.test(review?.code || '') ? 'Review References' : 'Review Project Aim, Objectives and Questions'}</a>
    </Modal>
  </details>;
}
