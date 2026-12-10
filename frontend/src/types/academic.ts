export interface AcademicQualityFinding {
  key: string; severity: string; code: string; message: string;
  artifactId: string; relatedIds: string[]; ignored: boolean;
}
export interface AcademicQualityView {
  completeness?: Array<{sectionId:string;kind:string;status:string;missingItems:string[]}>;
  claimSupport?: Array<{sectionId:string;referenceId:string;claim:string;evidence:string;status:string;reason:string}>;
  mappings?: Array<{ id: string; text: string; questions: Array<{ id: string; text: string; basis: string }> }>;
  reportId: string; documentType: string; policy: string; fingerprint: string; findings: AcademicQualityFinding[];
}
export interface AcademicContextView { summary: string; documentType: string; policy: string; fingerprint: string }
export interface ProjectDecision {id:string;label:string;value:string;origin:string;status:string;approvedBy:string|null}
