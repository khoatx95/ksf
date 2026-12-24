// PRD-006 in a real browser against the deployed factory: a person signs in, adds a passkey, sees a
// run and approves its design with that passkey. An agent submits the spec and design over MCP.

import { createHash, randomBytes } from 'node:crypto';
import { expect, test, type APIRequestContext, type Page } from '@playwright/test';

function setting(name: string): string {
  const value = process.env[name];
  if (value === undefined) {
    throw new Error(`${name} is not set`);
  }
  return value;
}

const CONTRACT = `openapi: 3.1.0
info:
  title: orders
  version: "1"
paths:
  /v1/orders/{id}:
    get:
      operationId: getOrder
      parameters:
        - name: id
          in: path
          required: true
          schema: {type: string, format: uuid}
      responses:
        "200":
          description: The order.
          content:
            application/json:
              schema: {$ref: "#/components/schemas/Order"}
components:
  schemas:
    Order:
      type: object
      required: [id]
      properties:
        id: {type: string, format: uuid}
`;

const SPEC = {
  entities: [{ name: 'Order', description: 'What a customer buys.' }],
  rules: [{ id: 'BR-001', statement: 'A quantity is positive.' }],
  useCases: [{ name: 'Read an order', description: 'A customer reads it.' }],
  assumptions: ['One shop.'],
  openQuestions: [{ question: 'Who may cancel?', answer: 'The customer.' }],
};

const MIGRATION = `create table customer_order (
    id uuid not null,
    constraint pk_customer_order primary key (id)
);
comment on table customer_order is 'One order.';
`;

interface Access {
  mcpUrl: string;
  clientId: string;
  scope: string;
  issuer: string;
}

/** A virtual authenticator, which verifies its user as a fingerprint reader would. */
async function addAuthenticator(page: Page) {
  const browser = await page.context().newCDPSession(page);
  await browser.send('WebAuthn.enable');
  await browser.send('WebAuthn.addVirtualAuthenticator', {
    options: {
      protocol: 'ctap2',
      transport: 'internal',
      hasResidentKey: true,
      hasUserVerification: true,
      isUserVerified: true,
      automaticPresenceSimulation: true,
    },
  });
}

/** The agent's token: the person, already signed in, consents in the same browser. */
async function agentToken(page: Page, access: Access): Promise<string> {
  const redirect = 'http://127.0.0.1:7777/callback';
  const verifier = randomBytes(32).toString('base64url');
  const tab = await page.context().newPage();
  await tab.route(`${redirect}**`, (route) => route.fulfill({ body: 'signed in' }));
  const query = new URLSearchParams({
    client_id: access.clientId,
    response_type: 'code',
    redirect_uri: redirect,
    scope: `openid ${access.scope}`,
    code_challenge: createHash('sha256').update(verifier).digest('base64url'),
    code_challenge_method: 'S256',
  });
  await tab.goto(`${access.issuer}/protocol/openid-connect/auth?${query.toString()}`);
  await tab.getByRole('button', { name: 'Yes' }).click();
  await tab.waitForURL(`${redirect}**`);
  const code = new URL(tab.url()).searchParams.get('code') ?? '';
  await tab.close();
  const response = await page.request.post(`${access.issuer}/protocol/openid-connect/token`, {
    form: {
      grant_type: 'authorization_code',
      client_id: access.clientId,
      redirect_uri: redirect,
      code,
      code_verifier: verifier,
    },
  });
  expect(response.ok()).toBeTruthy();
  return ((await response.json()) as { access_token: string }).access_token;
}

/** Calls one tool of the factory's MCP server and returns what it answered. */
async function tool(
  request: APIRequestContext,
  url: string,
  token: string,
  name: string,
  args: Record<string, unknown>,
): Promise<Record<string, unknown>> {
  const response = await request.post(url, {
    headers: {
      Authorization: `Bearer ${token}`,
      Accept: 'application/json, text/event-stream',
      'Content-Type': 'application/json',
      'MCP-Protocol-Version': '2026-07-28',
      'Mcp-Method': 'tools/call',
      'Mcp-Name': name,
    },
    data: {
      jsonrpc: '2.0',
      id: 1,
      method: 'tools/call',
      params: {
        name,
        arguments: args,
        _meta: {
          'io.modelcontextprotocol/protocolVersion': '2026-07-28',
          'io.modelcontextprotocol/clientInfo': { name: 'console-e2e', version: '1' },
          'io.modelcontextprotocol/clientCapabilities': {},
        },
      },
    },
  });
  const text = await response.text();
  expect(response.ok(), text).toBeTruthy();
  const data = text.startsWith('{')
    ? text
    : (text.split('\n').find((line) => line.startsWith('data:')) ?? '').slice(5);
  const answer = JSON.parse(data) as {
    result: { isError?: boolean; content: { text: string }[] };
  };
  const content = answer.result.content[0]?.text ?? '';
  expect(answer.result.isError ?? false, content).toBeFalsy();
  return JSON.parse(content) as Record<string, unknown>;
}

test('a person follows a run and approves its design with a passkey', async ({ page }) => {
  const person = setting('CONSOLE_E2E_USER');
  let authorization = '';
  page.on('request', (request) => {
    const header = request.headers()['authorization'];
    if (request.url().includes('/v1/') && header !== undefined) {
      authorization = header;
    }
  });
  await addAuthenticator(page);

  await page.goto('/console/');
  await page.getByLabel(/username/i).fill(person);
  await page.locator('input[name="password"]').fill(setting('CONSOLE_E2E_PASSWORD'));
  await page.getByRole('button', { name: /sign in/i }).click();
  await expect(page.getByRole('heading', { name: 'Projects' })).toBeVisible();

  await page.getByRole('link', { name: 'Passkeys' }).click();
  await page.getByLabel('Name of the new passkey').fill('e2e');
  await page.getByRole('button', { name: 'Add a passkey' }).click();
  await expect(page.getByRole('button', { name: 'Remove e2e' })).toBeVisible();

  await page.getByRole('link', { name: 'Projects' }).click();
  await page.getByLabel('Name', { exact: true }).fill(`console ${randomBytes(4).toString('hex')}`);
  await page.getByRole('button', { name: 'Create project' }).click();
  await expect(page.getByRole('heading', { name: 'Inputs' })).toBeVisible();
  const project = page.url().split('/').at(-1) ?? '';

  // The creator administers the project; to work on it and to approve needs those roles as well.
  const claims = JSON.parse(
    Buffer.from(authorization.split('.')[1] ?? '', 'base64url').toString(),
  ) as { sub: string };
  const members = await page.request.put(`/v1/projects/${project}/members`, {
    headers: { Authorization: authorization },
    data: {
      version: 0,
      members: [{ subject: claims.sub, roles: ['ADMINISTRATOR', 'DEVELOPER', 'APPROVER'] }],
    },
  });
  expect(members.ok()).toBeTruthy();

  await page.getByLabel('New input (Markdown)').fill('# Orders');
  await page.getByRole('button', { name: 'Submit input' }).click();
  await page.getByRole('button', { name: 'Start a run' }).click();
  await expect(page.getByText('WAITING_FOR_AGENT').first()).toBeVisible();
  const run = page.url().split('/').at(-1) ?? '';

  const granted = await page.request.put(`/v1/projects/${project}/agent-access`, {
    headers: { Authorization: authorization },
  });
  const access = (await granted.json()) as Access;
  const token = await agentToken(page, access);
  const call = (name: string, args: Record<string, unknown>) =>
    tool(page.request, access.mcpUrl, token, name, args);
  const task = await call('get_task', { runId: run });
  const held = { runId: run, claimId: task['claimId'] };
  const spec = await call('submit_spec', { ...held, requestId: crypto.randomUUID(), spec: SPEC });
  await call('submit_design', {
    ...held,
    requestId: crypto.randomUUID(),
    specVersion: spec['specVersion'],
    openapi: CONTRACT,
    migrations: [{ name: 'V1__create_order.sql', sql: MIGRATION }],
  });
  await expect(async () => {
    await page.reload();
    await expect(page.getByText('WAITING_FOR_APPROVAL').first()).toBeVisible({ timeout: 2000 });
  }).toPass({ timeout: 60_000 });

  const opened = Date.now();
  await page.getByRole('link', { name: 'Review the design' }).click();
  await expect(page.getByRole('heading', { name: 'API contract' })).toBeVisible();
  // NFR-002: a review page renders within 2 seconds.
  expect(Date.now() - opened).toBeLessThan(2000);
  await page.getByRole('button', { name: 'Approve with passkey' }).click();
  await expect(page.getByText('This run does not wait for a decision.')).toBeVisible();
  await expect(page.getByText('Approvals: 1 of 1')).toBeVisible();

  // PRD-007: the factory scaffolds the approved design and hands the run back to the agent.
  await expect(async () => {
    const next = await call('get_task', { runId: run });
    expect(next['locked']).toContain('pom.xml');
  }).toPass({ timeout: 60_000 });
});
