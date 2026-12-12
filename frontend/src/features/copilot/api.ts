import { api } from '../../api/client';
import type { CopilotSelection, CopilotContext, CopilotActionType, CopilotAnswer } from './types';
export const copilotApi = {
 context: (projectId: string, selection: CopilotSelection) => api.post<CopilotContext>(`/projects/${projectId}/copilot/context`, selection).then(r => r.data),
 ask: (projectId: string, body: { context: CopilotSelection; conversationId?: string; action: CopilotActionType; question: string }) => api.post<CopilotAnswer>(`/projects/${projectId}/copilot/ask`, body).then(r => r.data),
};
