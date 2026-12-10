import { api } from './client';
export interface TemporaryVisualReference {
  id: string; sourceType: 'TEMP_UPLOAD' | 'REMOTE_IMAGE' | 'PROJECT_EVIDENCE';
  originalFilename: string; mimeType: string; analysisStatus: string; analysisJson?: string;
  contentUrl: string; expiresAt: string;
}
export const visualReferenceApi = {
  upload: (project: string, sectionId: string, file: File) => {
    const data = new FormData(); data.append('file', file); data.append('sectionId', sectionId);
    return api.post<TemporaryVisualReference>(`/projects/${project}/visual-references/upload`, data).then(r => r.data);
  },
  select: (project: string, sectionId: string, evidenceId: string) => api.post<TemporaryVisualReference>(`/projects/${project}/visual-references/evidence`, { sectionId, evidenceId }).then(r => r.data),
  importUrl: (project: string, sectionId: string, url: string) => api.post<TemporaryVisualReference>(`/projects/${project}/visual-references/url`, { sectionId, url }).then(r => r.data),
  analyze: (project: string, id: string) => api.post<TemporaryVisualReference>(`/projects/${project}/visual-references/${id}/analyze`).then(r => r.data),
  remove: (project: string, id: string) => api.delete(`/projects/${project}/visual-references/${id}`),
  content: (path: string) => api.get<Blob>(path, { responseType: 'blob' }).then(r => r.data),
};
