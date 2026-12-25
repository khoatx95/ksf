import { useCallback } from 'react';
import type { Api, Publication } from '../api';
import { More, Problem, When } from '../ui/elements';
import { useAction, useLoaded, usePages } from '../ui/hooks';

const FINISHED = ['COMPLETED', 'STOPPED'];

export function RunPage({ api, projectId, runId }: { api: Api; projectId: string; runId: string }) {
  const run = useLoaded(useCallback(() => api.run(projectId, runId), [api, projectId, runId]));
  const history = usePages(
    useCallback(
      (cursor?: string) => api.history(projectId, runId, cursor),
      [api, projectId, runId],
    ),
  );
  const publication = useLoaded(
    useCallback(() => api.publication(projectId, runId), [api, projectId, runId]),
  );
  const action = useAction();
  const state = run.value?.state;

  const change = (call: () => Promise<unknown>) => {
    action.run(async () => {
      await call();
      run.reload();
      history.reload();
      publication.reload();
    });
  };

  return (
    <>
      <p>
        <a href={`#/projects/${projectId}`}>Back to the project</a>
      </p>
      <h1>Run {run.value?.number}</h1>
      <Problem text={run.error ?? history.error ?? publication.error ?? action.error} />
      {run.value !== undefined && (
        <p>
          <span className="state">{run.value.state}</span> from input version{' '}
          {run.value.inputVersion}, started by {run.value.startedBy}
        </p>
      )}
      <p className="actions">
        <a href={`#/projects/${projectId}/runs/${runId}/review`}>Review the design</a>
        <a href={`#/projects/${projectId}/runs/${runId}/code`}>Review the code</a>
        {state === 'PAUSED' && (
          <>
            <button
              type="button"
              disabled={action.busy}
              onClick={() => {
                change(() => api.resume(projectId, runId));
              }}
            >
              Resume with new retries
            </button>
            <button
              type="button"
              disabled={action.busy}
              onClick={() => {
                if (window.confirm('Withdraw the design approval and start again from step 1?')) {
                  change(() => api.redoDesign(projectId, runId));
                }
              }}
            >
              Redo the design
            </button>
          </>
        )}
        {state === 'AGENT_WORKING' && (
          <button
            type="button"
            disabled={action.busy}
            onClick={() => {
              change(() => api.releaseClaim(projectId, runId));
            }}
          >
            Release the agent&apos;s claim
          </button>
        )}
        {state !== undefined && !FINISHED.includes(state) && (
          <button
            type="button"
            disabled={action.busy}
            onClick={() => {
              if (window.confirm('Stop this run? A stopped run cannot be resumed.')) {
                change(() => api.stop(projectId, runId));
              }
            }}
          >
            Stop the run
          </button>
        )}
      </p>
      {publication.value != null && <Published publication={publication.value} />}
      <h2>History</h2>
      <ol>
        {history.items.map((entry) => (
          <li key={entry.number}>
            <When time={entry.occurredAt} />: {entry.event} by {entry.actor}, now{' '}
            <span className="state">{entry.to}</span>
            {entry.note !== undefined && <blockquote>{entry.note}</blockquote>}
          </li>
        ))}
      </ol>
      <More onClick={history.loadMore} />
    </>
  );
}

function Published({ publication }: { publication: Publication }) {
  const url = publication.pullRequestUrl;
  return (
    <>
      <h2>Pull request</h2>
      <p>
        <span className="state">{publication.state}</span> in {publication.repository}, branch{' '}
        {publication.branch}
        {url?.startsWith('https://') === true && (
          <>
            :{' '}
            <a href={url} target="_blank" rel="noreferrer">
              pull request {publication.pullRequestNumber}
            </a>
          </>
        )}
      </p>
      {publication.problem !== undefined && <blockquote>{publication.problem}</blockquote>}
      {publication.unreviewedCommit !== undefined && (
        <p role="alert">
          Commit {publication.unreviewedCommit} was added after the code was approved. The team needs
          to review it.
        </p>
      )}
    </>
  );
}
