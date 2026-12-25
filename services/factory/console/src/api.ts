// The factory's REST API as the console uses it. The shapes are those of api/openapi.yaml.

export interface ProjectSummary {
  id: string;
  name: string;
  requiresSecondApprover: boolean;
}

export interface Project extends ProjectSummary {
  version: number;
  members: { subject: string; roles: string[] }[];
}

export interface Page<T> {
  items: T[];
  nextCursor?: string;
}

export interface InputVersion {
  version: number;
  author: string;
  submittedAt: string;
  sizeBytes: number;
}

export interface Run {
  id: string;
  number: number;
  inputVersion: number;
  state: string;
  startedBy: string;
  createdAt: string;
  updatedAt: string;
}

export interface Transition {
  number: number;
  from: string;
  event: string;
  to: string;
  actor: string;
  occurredAt: string;
  note?: string;
}

export interface Design {
  version: number;
  specVersion: number;
  digest: string;
  spec: unknown;
  contract: string;
  migrations: { path: string; sql: string }[];
}

export interface Comparison {
  design: Design;
  breakingChanges: { location: string; description: string }[];
}

export interface Review {
  run: Run;
  design: Design;
  unansweredQuestions: string[];
  approvals: { approver: string; approvedAt: string }[];
  requiredApprovals: number;
  approved?: Comparison;
  lastReviewed?: Comparison;
  decidable: boolean;
  /** What the design breaks of the contract and migrations on main; absent for a new product. */
  againstMain?: Comparison['breakingChanges'];
}

export interface Finding {
  id: string;
  kind: string;
  rule: string;
  severity: string;
  path: string;
  line: number;
  message: string;
  blocking: boolean;
  cleared: boolean;
}

export interface CodeReview {
  codeVersion: number;
  treeDigest: string;
  blocking: boolean;
  findings: Finding[];
  rules: { alarmId: string; rule: string; status: string; score: number; cleared: boolean }[];
  deletedTests: string[];
  reviewedAt: string;
  clearedAlarms: {
    alarmId: string;
    codeVersion: number;
    summary: string;
    reason: string;
    clearedBy: string;
    clearedAt: string;
  }[];
  libraries: string[];
  approvals: { approver: string; approvedAt: string }[];
  requiredApprovals: number;
}

export interface Reminder {
  projectId: string;
  runId: string;
  runNumber: number;
  state: string;
  reminderNumber: number;
  waitingSince: string;
  remindedAt: string;
}

export interface Publication {
  state: 'PUBLISHING' | 'PUBLISHED' | 'CONFLICTED' | 'BLOCKED';
  repository: string;
  branch: string;
  codeVersion: number;
  pullRequestNumber?: number;
  pullRequestUrl?: string;
  problem?: string;
  unreviewedCommit?: string;
  updatedAt: string;
}

export type Decision = 'APPROVE' | 'REJECT';

export interface DecisionOptions {
  challengeId: string;
  challenge: string;
  relyingPartyId: string;
  allowedCredentialIds: string[];
}

export interface Assertion {
  credentialId: string;
  clientDataJson: string;
  authenticatorData: string;
  signature: string;
}

export interface DecisionResult {
  run: Run;
  approvals: number;
  requiredApprovals: number;
}

export interface Passkey {
  id: string;
  name: string;
  createdAt: string;
  lastUsedAt?: string;
}

export interface RegistrationOptions {
  challengeId: string;
  challenge: string;
  relyingPartyId: string;
  userId: string;
  excludedCredentialIds: string[];
}

export interface Registration {
  challengeId: string;
  name: string;
  credentialId: string;
  clientDataJson: string;
  attestationObject: string;
}

/** A request the factory refused, with the code of its problem detail. */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string | undefined,
    message: string,
  ) {
    super(message);
    this.name = 'ApiError';
  }
}

async function failure(response: Response): Promise<ApiError> {
  let problem: { code?: string; detail?: string; title?: string } = {};
  try {
    problem = (await response.json()) as typeof problem;
  } catch {
    // Not every refusal has a body.
  }
  const message = problem.detail ?? problem.title ?? `The request failed (${response.status})`;
  return new ApiError(response.status, problem.code, message);
}

export type Api = ReturnType<typeof createApi>;

/** The calls of the console, each with the signed-in person's current access token. */
export function createApi(token: () => Promise<string>, send: typeof fetch = fetch) {
  async function call(method: string, path: string, body?: string, type = 'application/json') {
    const headers: Record<string, string> = { Authorization: `Bearer ${await token()}` };
    const request: RequestInit = { method, headers };
    if (body !== undefined) {
      headers['Content-Type'] = type;
      request.body = body;
    }
    const response = await send(path, request);
    if (!response.ok) {
      throw await failure(response);
    }
    return response;
  }

  async function read<T>(method: string, path: string, body?: unknown): Promise<T> {
    const text = body === undefined ? undefined : JSON.stringify(body);
    return (await (await call(method, path, text)).json()) as T;
  }

  const page = (path: string, cursor?: string) =>
    cursor === undefined ? path : `${path}?cursor=${encodeURIComponent(cursor)}`;
  const project = (id: string) => `/v1/projects/${encodeURIComponent(id)}`;
  const run = (id: string, runId: string) => `${project(id)}/runs/${encodeURIComponent(runId)}`;

  return {
    projects: (cursor?: string) => read<Page<ProjectSummary>>('GET', page('/v1/projects', cursor)),
    project: (id: string) => read<Project>('GET', project(id)),
    createProject: (name: string, requiresSecondApprover: boolean) =>
      read<Project>('POST', '/v1/projects', { name, requiresSecondApprover }),
    inputs: (id: string, cursor?: string) =>
      read<Page<InputVersion>>('GET', page(`${project(id)}/inputs`, cursor)),
    submitInput: async (id: string, text: string) =>
      (await (
        await call('POST', `${project(id)}/inputs`, text, 'text/markdown')
      ).json()) as InputVersion,
    runs: (id: string, cursor?: string) =>
      read<Page<Run>>('GET', page(`${project(id)}/runs`, cursor)),
    startRun: (id: string, inputVersion: number) =>
      read<Run>('POST', `${project(id)}/runs`, { inputVersion }),
    run: (id: string, runId: string) => read<Run>('GET', run(id, runId)),
    history: (id: string, runId: string, cursor?: string) =>
      read<Page<Transition>>('GET', page(`${run(id, runId)}/history`, cursor)),
    stop: (id: string, runId: string) => read<Run>('POST', `${run(id, runId)}/stop`),
    releaseClaim: (id: string, runId: string) => read<Run>('DELETE', `${run(id, runId)}/claim`),
    review: (id: string, runId: string) => read<Review>('GET', `${run(id, runId)}/review`),
    startDecision: (id: string, runId: string, decision: Decision, digest: string) =>
      read<DecisionOptions>('POST', `${run(id, runId)}/decision-challenges`, { decision, digest }),
    approve: (
      id: string,
      runId: string,
      body: { digest: string; challengeId: string; assertion: Assertion },
    ) => read<DecisionResult>('POST', `${run(id, runId)}/approval`, body),
    reject: (
      id: string,
      runId: string,
      body: {
        digest: string;
        reason: string;
        challengeId: string;
        assertion: Assertion;
        designWrong?: boolean;
      },
    ) => read<DecisionResult>('POST', `${run(id, runId)}/rejection`, body),
    codeReview: (id: string, runId: string) =>
      read<CodeReview>('GET', `${run(id, runId)}/code-review`),
    resume: (id: string, runId: string) => read<Run>('POST', `${run(id, runId)}/resume`),
    redoDesign: (id: string, runId: string) => read<Run>('POST', `${run(id, runId)}/design-redo`),
    clearAlarm: (id: string, runId: string, alarmId: string, reason: string) =>
      read<Run>('POST', `${run(id, runId)}/cleared-alarms`, { alarmId, reason }),
    reminders: () => read<{ items: Reminder[] }>('GET', '/v1/reminders'),
    /** Null while nothing was published for the run, or publishing is off. */
    publication: async (id: string, runId: string): Promise<Publication | null> => {
      try {
        return await read<Publication>('GET', `${run(id, runId)}/publication`);
      } catch (error) {
        if (error instanceof ApiError && error.status === 404) {
          return null;
        }
        throw error;
      }
    },
    passkeys: (cursor?: string) => read<Page<Passkey>>('GET', page('/v1/passkeys', cursor)),
    startRegistration: () => read<RegistrationOptions>('POST', '/v1/passkeys/challenges'),
    register: (registration: Registration) => read<Passkey>('POST', '/v1/passkeys', registration),
    removePasskey: async (passkeyId: string) => {
      await call('DELETE', `/v1/passkeys/${encodeURIComponent(passkeyId)}`);
    },
  };
}
