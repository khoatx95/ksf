import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { Api, CodeReview, Run } from '../api';
import { CodeReviewPage } from '../pages/CodeReviewPage';
import { signDecision } from '../passkey';

vi.mock('../passkey', () => ({ signDecision: vi.fn() }));

const review: CodeReview = {
  codeVersion: 1,
  treeDigest: 'a'.repeat(64),
  blocking: false,
  findings: [
    {
      id: 'f1',
      kind: 'SECURITY',
      rule: 'open-redirect',
      severity: 'HIGH',
      path: 'src/A.java',
      line: 7,
      message: 'Redirects anywhere',
      blocking: true,
      cleared: false,
    },
  ],
  rules: [{ alarmId: 'rule:BR-001', rule: 'BR-001', status: 'UNTESTED', score: 0, cleared: false }],
  deletedTests: ['src/test/BTest.java'],
  reviewedAt: '2026-12-24T10:00:00Z',
  clearedAlarms: [
    {
      alarmId: 'f0',
      codeVersion: 1,
      summary: 'weak-hash in src/C.java',
      reason: 'Not a password.',
      clearedBy: 'ada',
      clearedAt: '2026-12-24T11:00:00Z',
    },
  ],
  libraries: ['org.example:thing'],
  approvals: [],
  requiredApprovals: 1,
};

const run: Run = {
  id: 'r',
  number: 1,
  inputVersion: 1,
  state: 'WAITING_FOR_APPROVAL',
  startedBy: 'ada',
  createdAt: '2026-12-24T10:00:00Z',
  updatedAt: '2026-12-24T10:00:00Z',
};

function show(state: string) {
  const api = {
    codeReview: vi.fn().mockResolvedValue(review),
    run: vi.fn().mockResolvedValue({ ...run, state }),
    startDecision: vi.fn().mockResolvedValue({ challengeId: 'c' }),
    reject: vi.fn().mockResolvedValue({}),
    clearAlarm: vi.fn().mockResolvedValue({}),
  };
  render(<CodeReviewPage api={api as unknown as Api} projectId="p" runId="r" />);
  return api;
}

afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

describe('CodeReviewPage', () => {
  it('shows the risks, the gaps, the libraries, the deleted tests and the cleared alarms', async () => {
    show('WAITING_FOR_APPROVAL');

    expect(await screen.findByText('org.example:thing')).toBeTruthy();
    expect(screen.getByText('src/test/BTest.java')).toBeTruthy();
    expect(screen.getByText('Not a password.')).toBeTruthy();
    expect(screen.getByText(/UNTESTED/)).toBeTruthy();
    expect(screen.queryByRole('button', { name: /Clear/ })).toBeNull();
  });

  it('rejects the code because the design is wrong', async () => {
    vi.mocked(signDecision).mockResolvedValue({
      credentialId: 'a',
      clientDataJson: 'b',
      authenticatorData: 'c',
      signature: 'd',
    });
    const api = show('WAITING_FOR_APPROVAL');

    fireEvent.change(await screen.findByLabelText('Reason to reject'), {
      target: { value: 'Wrong entity.' },
    });
    fireEvent.click(screen.getByLabelText('The design is wrong: pause the run'));
    fireEvent.click(screen.getByRole('button', { name: 'Reject with passkey' }));

    await waitFor(() => {
      expect(api.reject).toHaveBeenCalledWith(
        'p',
        'r',
        expect.objectContaining({ reason: 'Wrong entity.', designWrong: true }),
      );
    });
  });

  it('clears a false alarm of a paused run with a reason', async () => {
    const api = show('PAUSED');

    fireEvent.change(await screen.findByLabelText(/Why open-redirect at line 7/), {
      target: { value: 'The host is fixed.' },
    });
    fireEvent.click(screen.getByRole('button', { name: 'Clear open-redirect at line 7' }));

    await waitFor(() => {
      expect(api.clearAlarm).toHaveBeenCalledWith('p', 'r', 'f1', 'The host is fixed.');
    });
    expect(screen.queryByRole('button', { name: 'Approve with passkey' })).toBeNull();
  });
});
