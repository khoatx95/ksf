import { describe, expect, it } from 'vitest';
import { parseRoute } from '../route';

const PROJECT = '11111111-1111-1111-1111-111111111111';
const RUN = '22222222-2222-2222-2222-222222222222';

describe('parseRoute', () => {
  it.each([
    ['', { page: 'projects' }],
    ['#/', { page: 'projects' }],
    ['#/passkeys', { page: 'passkeys' }],
    [`#/projects/${PROJECT}`, { page: 'project', projectId: PROJECT }],
    [`#/projects/${PROJECT}/runs/${RUN}`, { page: 'run', projectId: PROJECT, runId: RUN }],
    [`#/projects/${PROJECT}/runs/${RUN}/review`, { page: 'review', projectId: PROJECT, runId: RUN }],
    [`#/projects/${PROJECT}/runs/${RUN}/code`, { page: 'code', projectId: PROJECT, runId: RUN }],
    ['#/projects/../../v1', { page: 'projects' }],
  ])('reads %s', (hash, route) => {
    expect(parseRoute(hash)).toEqual(route);
  });
});
