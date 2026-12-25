import { useCallback, useState, type SyntheticEvent } from 'react';
import type { Api, Comparison, Decision, Design, Review } from '../api';
import { signDecision } from '../passkey';
import { Problem, When } from '../ui/elements';
import { useAction, useLoaded } from '../ui/hooks';
import { Changes } from './Changes';
import { Spec } from './Spec';

export function ReviewPage(props: { api: Api; projectId: string; runId: string }) {
  const { api, projectId, runId } = props;
  const review = useLoaded(
    useCallback(() => api.review(projectId, runId), [api, projectId, runId]),
  );
  return (
    <>
      <p>
        <a href={`#/projects/${projectId}/runs/${runId}`}>Back to the run</a>
      </p>
      <h1>Design review</h1>
      <Problem text={review.error} />
      {review.value === undefined ? (
        review.error === undefined && <p>Loading…</p>
      ) : (
        <>
          <Summary review={review.value} />
          <Decide {...props} review={review.value} decided={review.reload} />
          <Content design={review.value.design} />
          <AgainstMain breaking={review.value.againstMain} />
          <Compared title="Against the previously approved design" with={review.value.approved} current={review.value.design} />
          <Compared title="Since your last review" with={review.value.lastReviewed} current={review.value.design} />
        </>
      )}
    </>
  );
}

function Summary({ review }: { review: Review }) {
  return (
    <>
      <p>
        Design version {review.design.version} of spec version {review.design.specVersion}, run{' '}
        <span className="state">{review.run.state}</span>
      </p>
      <p className="digest">Digest {review.design.digest}</p>
      {review.unansweredQuestions.length > 0 && (
        <>
          <p>
            <strong>Unanswered questions block the approval.</strong> Answer them in a rejection; the
            agent then submits a new spec.
          </p>
          <ul>
            {review.unansweredQuestions.map((question) => (
              <li key={question}>{question}</li>
            ))}
          </ul>
        </>
      )}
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

function Decide(props: {
  api: Api;
  projectId: string;
  runId: string;
  review: Review;
  decided: () => void;
}) {
  const { api, projectId, runId, review, decided } = props;
  const [reason, setReason] = useState('');
  const action = useAction();
  if (review.run.state !== 'WAITING_FOR_APPROVAL' || !review.decidable) {
    return <p>This run does not wait for a decision.</p>;
  }
  const { digest } = review.design;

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
      await api.reject(projectId, runId, { ...(await confirm('REJECT')), reason });
      decided();
    });
  };

  return (
    <section aria-label="Decision">
      <h2>Decision</h2>
      <Problem text={action.error} />
      <button
        type="button"
        disabled={action.busy || review.unansweredQuestions.length > 0}
        onClick={approve}
      >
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
        <button type="submit" disabled={action.busy}>
          Reject with passkey
        </button>
      </form>
    </section>
  );
}

function Content({ design }: { design: Design }) {
  return (
    <>
      <Spec spec={design.spec} />
      <h2>API contract</h2>
      <pre>{design.contract}</pre>
      <h2>Database schema</h2>
      {design.migrations.map((migration) => (
        <div key={migration.path}>
          <h3>{migration.path}</h3>
          <pre>{migration.sql}</pre>
        </div>
      ))}
    </>
  );
}

function Compared(props: { title: string; with: Comparison | undefined; current: Design }) {
  const { title, current } = props;
  const earlier = props.with;
  return (
    <section aria-label={title}>
      <h2>{title}</h2>
      {earlier === undefined ? (
        <p>There is no earlier design to compare with.</p>
      ) : (
        <>
          <h3>Breaking changes</h3>
          <Breaking changes={earlier.breakingChanges} />
          <Changes earlier={earlier.design} current={current} />
        </>
      )}
    </section>
  );
}

function AgainstMain({ breaking }: { breaking: Comparison['breakingChanges'] | undefined }) {
  if (breaking === undefined) {
    return null;
  }
  return (
    <section aria-label="Against the product on main">
      <h2>Against the product on main</h2>
      <h3>Breaking changes</h3>
      <Breaking changes={breaking} />
    </section>
  );
}

function Breaking({ changes }: { changes: Comparison['breakingChanges'] }) {
  if (changes.length === 0) {
    return <p>None found.</p>;
  }
  return (
    <ul>
      {changes.map((change) => (
        <li key={`${change.location} ${change.description}`}>
          <code>{change.location}</code>: {change.description}
        </li>
      ))}
    </ul>
  );
}
