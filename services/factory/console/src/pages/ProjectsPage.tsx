import { useState, type SyntheticEvent } from 'react';
import type { Api } from '../api';
import { More, Problem } from '../ui/elements';
import { useAction, usePages } from '../ui/hooks';

export function ProjectsPage({ api }: { api: Api }) {
  const projects = usePages(api.projects);
  const [name, setName] = useState('');
  const [secondApprover, setSecondApprover] = useState(false);
  const action = useAction();

  const create = (event: SyntheticEvent) => {
    event.preventDefault();
    action.run(async () => {
      const project = await api.createProject(name, secondApprover);
      window.location.hash = `#/projects/${project.id}`;
    });
  };

  return (
    <>
      <h1>Projects</h1>
      <Problem text={projects.error} />
      {projects.loading && <p>Loading…</p>}
      <ul>
        {projects.items.map((project) => (
          <li key={project.id}>
            <a href={`#/projects/${project.id}`}>{project.name}</a>
          </li>
        ))}
      </ul>
      <More onClick={projects.loadMore} />
      <h2>New project</h2>
      <form onSubmit={create}>
        <label>
          Name
          <input
            value={name}
            required
            maxLength={100}
            onChange={(event) => {
              setName(event.target.value);
            }}
          />
        </label>
        <label className="inline">
          <input
            type="checkbox"
            checked={secondApprover}
            onChange={(event) => {
              setSecondApprover(event.target.checked);
            }}
          />
          Needs a second approver
        </label>
        <button type="submit" disabled={action.busy}>
          Create project
        </button>
        <Problem text={action.error} />
      </form>
    </>
  );
}
