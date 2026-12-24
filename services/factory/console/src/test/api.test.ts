import { describe, expect, it, vi } from 'vitest';
import { ApiError, createApi } from '../api';

const answer = (status: number, body: unknown) =>
  vi.fn<typeof fetch>().mockResolvedValue(new Response(JSON.stringify(body), { status }));

describe('createApi', () => {
  it('sends the token and the body', async () => {
    const send = answer(200, { id: 'r' });

    await createApi(() => Promise.resolve('token-1'), send).startRun('p', 3);

    expect(send).toHaveBeenCalledWith('/v1/projects/p/runs', {
      method: 'POST',
      headers: { Authorization: 'Bearer token-1', 'Content-Type': 'application/json' },
      body: '{"inputVersion":3}',
    });
  });

  it('sends an input as Markdown', async () => {
    const send = answer(201, { version: 1 });

    await createApi(() => Promise.resolve('t'), send).submitInput('p', '# Orders');

    expect(send).toHaveBeenCalledWith(
      '/v1/projects/p/inputs',
      expect.objectContaining({
        body: '# Orders',
        headers: { Authorization: 'Bearer t', 'Content-Type': 'text/markdown' },
      }),
    );
  });

  it('asks for the next page with its cursor', async () => {
    const send = answer(200, { items: [] });

    await createApi(() => Promise.resolve('t'), send).runs('p', 'a b');

    expect(send).toHaveBeenCalledWith('/v1/projects/p/runs?cursor=a%20b', expect.anything());
  });

  it('turns a refusal into an error with its code', async () => {
    const send = answer(409, { code: 'CONTENT_CHANGED', detail: 'The content changed' });

    const refused = createApi(() => Promise.resolve('t'), send).review('p', 'r');

    await expect(refused).rejects.toEqual(
      new ApiError(409, 'CONTENT_CHANGED', 'The content changed'),
    );
  });
});
