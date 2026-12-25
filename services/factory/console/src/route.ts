// The console's pages live in the URL fragment, so the factory serves one file for all of them.

export type Route =
  | { page: 'projects' }
  | { page: 'passkeys' }
  | { page: 'project'; projectId: string }
  | { page: 'run'; projectId: string; runId: string }
  | { page: 'review'; projectId: string; runId: string }
  | { page: 'code'; projectId: string; runId: string };

const ID = '([0-9a-fA-F-]{36})';
const REVIEW = new RegExp(`^#/projects/${ID}/runs/${ID}/review$`);
const CODE = new RegExp(`^#/projects/${ID}/runs/${ID}/code$`);
const RUN = new RegExp(`^#/projects/${ID}/runs/${ID}$`);
const PROJECT = new RegExp(`^#/projects/${ID}$`);

export function parseRoute(hash: string): Route {
  if (hash === '#/passkeys') {
    return { page: 'passkeys' };
  }
  const review = REVIEW.exec(hash);
  if (review?.[1] !== undefined && review[2] !== undefined) {
    return { page: 'review', projectId: review[1], runId: review[2] };
  }
  const code = CODE.exec(hash);
  if (code?.[1] !== undefined && code[2] !== undefined) {
    return { page: 'code', projectId: code[1], runId: code[2] };
  }
  const run = RUN.exec(hash);
  if (run?.[1] !== undefined && run[2] !== undefined) {
    return { page: 'run', projectId: run[1], runId: run[2] };
  }
  const project = PROJECT.exec(hash);
  if (project?.[1] !== undefined) {
    return { page: 'project', projectId: project[1] };
  }
  return { page: 'projects' };
}
