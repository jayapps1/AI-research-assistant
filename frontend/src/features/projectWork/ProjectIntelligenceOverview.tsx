import { ProjectReadiness } from '../intelligence/ProjectReadiness';
import { Card } from '../../components/ui';
import { useProjectIntelligence } from './useProjectIntelligence';

export function ProjectIntelligenceOverview({ projectId }: { projectId: string }) {
  const query = useProjectIntelligence(projectId);
  if (query.isPending) return <p>Loading Project Work summary...</p>;
  if (query.isError) return <p>Project Work summary unavailable. <button type="button" onClick={() => query.refetch()}>Retry Project Work Summary</button></p>;
  const data = query.data;
  return <><ProjectReadiness projectId={projectId} compact /><Card><h3>Project Intelligence</h3><p>{data.workflow.templateName} / {data.workflow.projectStage}</p><p>{data.overallCompletion === null ? 'Progress not measured' : `${data.overallCompletion}% of required workflow milestones`}</p>{data.modules.filter(m => m.required && m.missingRequirements.length).slice(0, 3).map(m => <p key={m.key}>{m.label}: {m.missingRequirements[0]}</p>)}</Card></>;
}
