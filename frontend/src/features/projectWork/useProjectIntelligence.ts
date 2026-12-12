import { useEffect } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { projectWorkApi } from '../../api/endpoints';
import { registerProjectWorkInvalidation } from './projectWorkInvalidation';
export const intelligenceKey = (id: string) => ['project-intelligence', id] as const;
export function useProjectIntelligence(projectId: string) {
  const client = useQueryClient();
  useEffect(() => registerProjectWorkInvalidation(client), [client]);
  return useQuery({ queryKey: intelligenceKey(projectId), queryFn: () => projectWorkApi.summary(projectId), enabled: !!projectId, staleTime: 10_000 });
}
