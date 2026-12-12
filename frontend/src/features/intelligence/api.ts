import { api } from '../../api/client';
import type { AnalysisIntelligence, Readiness, Traceability } from './types';
export const intelligenceApi = {
 analysis: (id: string) => api.get<AnalysisIntelligence>(`/projects/${id}/analysis-intelligence`).then(r => r.data),
 readiness: (id: string) => api.get<Readiness>(`/projects/${id}/readiness`).then(r => r.data),
 traceability: (id: string) => api.get<{ structured: Traceability }>(`/projects/${id}/traceability-matrix`).then(r => r.data.structured),
};
