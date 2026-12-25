import { cleanup, render, screen } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { createApi, type Api, type Publication, type Run } from '../api';
import { RunPage } from '../pages/RunPage';

const run: Run = {
  id: 'r',
  number: 1,
  inputVersion: 1,
  state: 'PAUSED',
  startedBy: 'ada',
  createdAt: '2026-12-25T10:00:00Z',
  updatedAt: '2026-12-25T10:00:00Z',
};

function show(publication: Publication | null) {
  const api = {
    run: vi.fn().mockResolvedValue(run),
    history: vi.fn().mockResolvedValue({ items: [] }),
    publication: vi.fn().mockResolvedValue(publication),
  };
  render(<RunPage api={api as unknown as Api} projectId="p" runId="r" />);
  return api;
}

describe('the pull request of a run', () => {
  afterEach(cleanup);

  it('links the pull request and says why publishing stopped', async () => {
    show({
      state: 'BLOCKED',
      repository: 'acme/orders',
      branch: 'factory/run-1-abc',
      codeVersion: 1,
      pullRequestNumber: 7,
      pullRequestUrl: 'https://github.com/acme/orders/pull/7',
      problem: 'The branch has commits that the factory did not make.',
      updatedAt: '2026-12-25T10:00:00Z',
    });

    const link = await screen.findByRole('link', { name: 'pull request 7' });
    expect(link.getAttribute('href')).toBe('https://github.com/acme/orders/pull/7');
    expect(screen.getByText(/did not make/)).toBeDefined();
  });

  it('warns of a commit added after approval', async () => {
    show({
      state: 'PUBLISHED',
      repository: 'acme/orders',
      branch: 'factory/run-1-abc',
      codeVersion: 1,
      unreviewedCommit: 'abc123',
      updatedAt: '2026-12-25T10:00:00Z',
    });

    const warning = await screen.findByRole('alert');
    expect(warning.textContent).toContain('abc123');
  });

  it('shows nothing before anything was published', async () => {
    show(null);

    await screen.findByText('PAUSED');
    expect(screen.queryByText('Pull request')).toBeNull();
  });

  it('reads no publication as none', async () => {
    const send = vi.fn().mockResolvedValue(
      new Response('{"code":"PUBLICATION_NOT_FOUND"}', { status: 404 }),
    );

    const api = createApi(() => Promise.resolve('token'), send);

    await expect(api.publication('p', 'r')).resolves.toBeNull();
  });
});
