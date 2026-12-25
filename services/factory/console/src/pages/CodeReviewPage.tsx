import { useCallback, useState, type SyntheticEvent } from 'react';
import type { Api, CodeReview, Decision, Run } from '../api';
import { signDecision } from '../passkey';
import { Problem, When } from '../ui/elements';
import { useAction, useLoaded } from '../ui/hooks';

interface Props {
  api: Api;
  projectId: string;
  runId: string;
}

// An alarm is cleared while the run waits for a person or for an agent (PRD-011 FR-005).
const CLEARABLE = ['PAUSED', 'WAITING_FOR_AGENT'];

export function CodeReviewPage(props: Props) {
  const { api, projectId, runId } = props;
  const review = useLoaded(
    useCallback(() => api.codeReview(projectId, runId), [api, projectId, runId]),
  );
  const run = useLoaded(useCallback(() => api.run(projectId, runId), [api, projectId, runId]));
  const reload = () => {
    review.reload();
    run.reload();
  };
  return (
    <>
      <p>
        <a href={`#/projects/${projectId}/runs/${runId}`}>Back to the run</a>
      </p>
      <h1>Code review</h1>
      <Problem text={review.error ?? run.error} />
      {review.value === undefined || run.value === undefined ? (
        (review.error ?? run.error) === undefined && <p>Loading…</p>
      ) : (
        <>
          <Summary review={review.value} run={run.value} />
          <Findings {...props} review={review.value} state={run.value.state} changed={reload} />
          <Rules {...props} review={review.value} state={run.value.state} changed={reload} />
          <Listed title="Added libraries" items={review.value.libraries} />
          <Listed title="Deleted tests" items={review.value.deletedTests} />
          <Cleared review={review.value} />
          <Decide {...props} review={review.value} run={run.value} decided={reload} />
        </>
      )}
    </>
  );
}

function Summary({ review, run }: { review: CodeReview; run: Run }) {
  return (
    <>
      <p>
        Code version {review.codeVersion}, reviewed <When time={review.reviewedAt} />, run{' '}
        <span className="state">{run.state}</span>
      </p>
      <p className="digest">Digest {review.treeDigest}</p>
      <p>
        Approvals: {review.approvals.length} of {review.requiredApprovals}
      </p>
      <ul>
        {review.approvals.map((approval) => (
          <li key={approval.approver}>
            {approval.approver}, <When time={approval.approvedAt} />
          </li>
        ))}
      </ul>
    </>
  );
}

type Alarms = Props & { review: CodeReview; state: string; changed: () => void };

function Findings(props: Alarms) {
  const { review, state } = props;
  return (
    <section aria-label="Risks">
      <h2>Risks</h2>
      {review.findings.length === 0 && <p>The scanners found nothing.</p>}
      <ul>
        {review.findings.map((finding) => (
          <li key={`${finding.kind} ${finding.rule} ${finding.path} ${finding.line}`}>
            <strong>{finding.severity}</strong> {finding.rule} in{' '}
            <code>
              {finding.path}:{finding.line}
            </code>
            : {finding.message}
            {finding.cleared && ' (cleared as a false alarm)'}
            {finding.blocking && !finding.cleared && CLEARABLE.includes(state) && finding.id && (
              <Clear {...props} alarmId={finding.id} label={`${finding.rule} at line ${finding.line}`} />
            )}
          </li>
        ))}
      </ul>
    </section>
  );
}

function Rules(props: Alarms) {
  const { review, state } = props;
  const gaps = review.rules.filter((rule) => rule.status !== 'TESTED');
  return (
    <section aria-label="Test gaps">
      <h2>Test gaps</h2>
      {gaps.length === 0 && <p>Every numbered rule is tested.</p>}
      <ul>
        {gaps.map((rule) => (
          <li key={rule.alarmId}>
            <strong>{rule.rule}</strong>: {rule.status}, score {rule.score}%
            {rule.cleared && ' (cleared as a false alarm)'}
            {rule.status === 'WEAK' && !rule.cleared && CLEARABLE.includes(state) && (
              <Clear {...props} alarmId={rule.alarmId} label={rule.rule} />
            )}
          </li>
        ))}
      </ul>
    </section>
  );
}

function Clear(props: Alarms & { alarmId: string; label: string }) {
  const { api, projectId, runId, alarmId, label, changed } = props;
  const [reason, setReason] = useState('');
  const action = useAction();
  const clear = (event: SyntheticEvent) => {
    event.preventDefault();
    action.run(async () => {
      await api.clearAlarm(projectId, runId, alarmId, reason);
      changed();
    });
  };
  return (
    <form onSubmit={clear}>
      <label>
        Why {label} is a false alarm
        <input
          value={reason}
          required
          maxLength={4000}
          onChange={(event) => {
            setReason(event.target.value);
          }}
        />
      </label>
      <button type="submit" disabled={action.busy}>
        Clear {label}
      </button>
      <Problem text={action.error} />
    </form>
  );
}

function Listed({ title, items }: { title: string; items: string[] }) {
  return (
    <section aria-label={title}>
      <h2>{title}</h2>
      {items.length === 0 && <p>None.</p>}
      <ul>
        {items.map((item) => (
          <li key={item}>
            <code>{item}</code>
          </li>
        ))}
      </ul>
    </section>
  );
}

function Cleared({ review }: { review: CodeReview }) {
  return (
    <section aria-label="Cleared alarms">
      <h2>Cleared alarms</h2>
      {review.clearedAlarms.length === 0 && <p>None.</p>}
      <ul>
        {review.clearedAlarms.map((alarm) => (
          <li key={`${alarm.alarmId} ${alarm.codeVersion}`}>
            {alarm.summary}, cleared by {alarm.clearedBy} <When time={alarm.clearedAt} />
            <blockquote>{alarm.reason}</blockquote>
          </li>
        ))}
      </ul>
    </section>
  );
}

function Decide(props: Props & { review: CodeReview; run: Run; decided: () => void }) {
  const { api, projectId, runId, review, run, decided } = props;
  const [reason, setReason] = useState('');
  const [designWrong, setDesignWrong] = useState(false);
  const action = useAction();
  if (run.state !== 'WAITING_FOR_APPROVAL') {
    return <p>This run does not wait for a decision.</p>;
  }
  const digest = review.treeDigest;

  const confirm = async (decision: Decision) => {
    const options = await api.startDecision(projectId, runId, decision, digest);
    return { digest, challengeId: options.challengeId, assertion: await signDecision(options) };
  };
  const approve = () => {
    action.run(async () => {
      await api.approve(projectId, runId, await confirm('APPROVE'));
      decided();
    });
  };
  const reject = (event: SyntheticEvent) => {
    event.preventDefault();
    action.run(async () => {
      await api.reject(projectId, runId, { ...(await confirm('REJECT')), reason, designWrong });
      decided();
    });
  };

  return (
    <section aria-label="Decision">
      <h2>Decision</h2>
      <Problem text={action.error} />
      <button type="button" disabled={action.busy || review.blocking} onClick={approve}>
        Approve with passkey
      </button>
      <form onSubmit={reject}>
        <label>
          Reason to reject
          <textarea
            value={reason}
            required
            maxLength={4000}
            rows={4}
            onChange={(event) => {
              setReason(event.target.value);
            }}
          />
        </label>
        <label className="inline">
          <input
            type="checkbox"
            checked={designWrong}
            onChange={(event) => {
              setDesignWrong(event.target.checked);
            }}
          />
          The design is wrong: pause the run
        </label>
        <button type="submit" disabled={action.busy}>
          Reject with passkey
        </button>
      </form>
    </section>
  );
}
