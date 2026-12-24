import { useCallback, useState, type SyntheticEvent } from 'react';
import type { Api } from '../api';
import { More, Problem, When } from '../ui/elements';
import { useAction, useLoaded, usePages } from '../ui/hooks';

export function ProjectPage({ api, projectId }: { api: Api; projectId: string }) {
  const project = useLoaded(useCallback(() => api.project(projectId), [api, projectId]));
  const inputs = usePages(
    useCallback((cursor?: string) => api.inputs(projectId, cursor), [api, projectId]),
  );
  const runs = usePages(
    useCallback((cursor?: string) => api.runs(projectId, cursor), [api, projectId]),
  );
  const [text, setText] = useState('');
  const action = useAction();

  const submit = (event: SyntheticEvent) => {
    event.preventDefault();
    action.run(async () => {
      await api.submitInput(projectId, text);
      setText('');
      inputs.reload();
    });
  };
  const start = (version: number) => {
    action.run(async () => {
      const run = await api.startRun(projectId, version);
      window.location.hash = `#/projects/${projectId}/runs/${run.id}`;
    });
  };

  return (
    <>
      <h1>{project.value?.name ?? 'Project'}</h1>
      <Problem text={project.error ?? inputs.error ?? runs.error ?? action.error} />

      <h2>Runs</h2>
      {!runs.loading && runs.items.length === 0 && <p>No run yet.</p>}
      <ul>
        {runs.items.map((run) => (
          <li key={run.id}>
            <a href={`#/projects/${projectId}/runs/${run.id}`}>Run {run.number}</a>{' '}
            <span className="state">{run.state}</span> started by {run.startedBy},{' '}
            <When time={run.createdAt} />
          </li>
        ))}
      </ul>
      <More onClick={runs.loadMore} />

      <h2>Inputs</h2>
      <ul>
        {inputs.items.map((input) => (
          <li key={input.version}>
            Version {input.version} by {input.author}, <When time={input.submittedAt} />{' '}
            <button
              type="button"
              disabled={action.busy}
              onClick={() => {
                start(input.version);
              }}
            >
              Start a run
            </button>
          </li>
        ))}
      </ul>
      <More onClick={inputs.loadMore} />
      <form onSubmit={submit}>
        <label>
          New input (Markdown)
          <textarea
            value={text}
            required
            rows={10}
            onChange={(event) => {
              setText(event.target.value);
            }}
          />
        </label>
        <button type="submit" disabled={action.busy}>
          Submit input
        </button>
      </form>
    </>
  );
}
