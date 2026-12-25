import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { Api, Design, Review } from '../api';
import { ReviewPage } from '../pages/ReviewPage';
import { signDecision } from '../passkey';

vi.mock('../passkey', () => ({ signDecision: vi.fn() }));

const design: Design = {
  version: 2,
  specVersion: 1,
  digest: 'd'.repeat(64),
  spec: {
    openQuestions: [{ question: 'Which currency?', answer: '' }],
    useCases: [{ name: 'Read an order' }],
  },
  contract: 'paths: {}\n',
  migrations: [{ path: 'db/migration/V1__a.sql', sql: 'create table a();' }],
};

const review: Review = {
  run: {
    id: 'r',
    number: 1,
    inputVersion: 1,
    state: 'WAITING_FOR_APPROVAL',
    startedBy: 'ada',
    createdAt: '2026-12-24T10:00:00Z',
    updatedAt: '2026-12-24T10:00:00Z',
  },
  design,
  unansweredQuestions: [],
  approvals: [],
  requiredApprovals: 1,
  decidable: true,
  lastReviewed: {
    design: { ...design, version: 1, contract: 'paths:\n  /v1/a: {}\n' },
    breakingChanges: [{ location: 'GET /v1/a', description: 'The operation was removed' }],
  },
};

const options = { challengeId: 'c', challenge: '', relyingPartyId: '', allowedCredentialIds: [] };

function show(shown: Review) {
  const api = {
    review: vi.fn().mockResolvedValue(shown),
    startDecision: vi.fn().mockResolvedValue(options),
    approve: vi.fn().mockResolvedValue({}),
    reject: vi.fn().mockResolvedValue({}),
  };
  render(<ReviewPage api={api as unknown as Api} projectId="p" runId="r" />);
  return api;
}

const button = (name: string) => screen.findByRole<HTMLButtonElement>('button', { name });

afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

describe('ReviewPage', () => {
  it('shows the spec, the contract, the schema and what changed', async () => {
    show(review);

    expect(await screen.findByText('Which currency?')).toBeTruthy();
    expect(screen.getByText('Use cases')).toBeTruthy();
    expect(screen.getByText('No answer')).toBeTruthy();
    expect(screen.getByRole('heading', { name: 'db/migration/V1__a.sql' })).toBeTruthy();
    expect(screen.getByText('GET /v1/a')).toBeTruthy();
    expect(screen.getByText(/- \/v1\/a: \{\}/)).toBeTruthy();
    expect(screen.getByText('There is no earlier design to compare with.')).toBeTruthy();
  });

  it('shows what the design breaks of the product on main', async () => {
    show({
      ...review,
      againstMain: [{ location: 'GET /v1/b', description: 'The property was removed' }],
    });

    expect(await screen.findByRole('heading', { name: 'Against the product on main' })).toBeTruthy();
    expect(screen.getByText('GET /v1/b')).toBeTruthy();
  });

  it('approves the shown digest with a passkey signature', async () => {
    vi.mocked(signDecision).mockResolvedValue({
      credentialId: 'a',
      clientDataJson: 'b',
      authenticatorData: 'c',
      signature: 'd',
    });
    const api = show(review);

    fireEvent.click(await button('Approve with passkey'));

    await waitFor(() => {
      expect(api.review).toHaveBeenCalledTimes(2);
    });
    expect(api.startDecision).toHaveBeenCalledWith('p', 'r', 'APPROVE', design.digest);
    expect(api.approve).toHaveBeenCalledWith('p', 'r', {
      digest: design.digest,
      challengeId: 'c',
      assertion: { credentialId: 'a', clientDataJson: 'b', authenticatorData: 'c', signature: 'd' },
    });
  });

  it('does not approve while a question is open, but rejects with a reason', async () => {
    const api = show({ ...review, unansweredQuestions: ['Which currency?'] });

    expect((await button('Approve with passkey')).disabled).toBe(true);
    fireEvent.change(screen.getByLabelText('Reason to reject'), { target: { value: 'Euro.' } });
    fireEvent.click(await button('Reject with passkey'));

    await waitFor(() => {
      expect(api.reject).toHaveBeenCalledWith(
        'p',
        'r',
        expect.objectContaining({ reason: 'Euro.' }),
      );
    });
  });

  it('says when a decision was not confirmed', async () => {
    vi.mocked(signDecision).mockRejectedValue(new Error('The decision was not confirmed'));
    const api = show(review);

    fireEvent.click(await button('Approve with passkey'));

    expect((await screen.findByRole('alert')).textContent).toBe('The decision was not confirmed');
    expect(api.approve).not.toHaveBeenCalled();
  });

  it('offers no decision on a run that does not wait', async () => {
    show({ ...review, run: { ...review.run, state: 'COMPLETED' } });

    expect(await screen.findByText('This run does not wait for a decision.')).toBeTruthy();
    expect(screen.queryByRole('button', { name: 'Approve with passkey' })).toBeNull();
  });
});
