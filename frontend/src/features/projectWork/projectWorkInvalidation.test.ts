import { QueryClient } from '@tanstack/react-query';
import { expect, it } from 'vitest';
import { registerProjectWorkInvalidation } from './projectWorkInvalidation';
import { announceProjectWorkChange } from './projectWorkEvents';
import { workFixture } from '../../test/projectWorkFixtures';
it('invalidates an inactive report summary after navigation without invalidating another project', () => {
 const client = new QueryClient(); const own = workFixture(); const other = workFixture(); other.project.projectId='other'; other.reportId='other-report';
 own.reportSections=[{reportId:'report-a',chapterId:'chapter-a',sectionId:'section-a',chapterTitle:'Results',heading:'Testing',semanticPurpose:'TESTING',status:'DRAFT',savedContent:false,targetRoute:'/app/projects/project-a/report'}];
 client.setQueryData(['project-intelligence','project-a'],own);client.setQueryData(['project-intelligence','other'],other);
 const unregister=registerProjectWorkInvalidation(client);
 announceProjectWorkChange('/report-sections/section-a','patch',{});
 expect(client.getQueryState(['project-intelligence','project-a'])?.isInvalidated).toBe(true);
 expect(client.getQueryState(['project-intelligence','other'])?.isInvalidated).toBe(false);
 unregister();client.clear();
});
it('maps dataset-import responses and methodology writes to cached project-owned metadata', () => {
 const client=new QueryClient();const own=workFixture();own.datasets=[{id:'dataset-a',name:'Dataset',status:'DRAFT',records:0,variables:0,targetRoute:'/app/projects/project-a/data'}];
 client.setQueryData(['project-intelligence','project-a'],own);const unregister=registerProjectWorkInvalidation(client);
 announceProjectWorkChange('/dataset-imports/job-a/confirm','post',{datasetId:'dataset-a'});
 expect(client.getQueryState(['project-intelligence','project-a'])?.isInvalidated).toBe(true);
 client.setQueryData(['project-intelligence','project-a'],own);client.setQueryData(['methodologies','project-a'],[{id:'method-a'}]);
 announceProjectWorkChange('/methodologies/method-a/populations','post',{});
 expect(client.getQueryState(['project-intelligence','project-a'])?.isInvalidated).toBe(true);
 unregister();client.clear();
});
