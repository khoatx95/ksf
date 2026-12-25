import { useSyncExternalStore } from 'react';
import type { Api } from './api';
import type { Session } from './auth';
import { CodeReviewPage } from './pages/CodeReviewPage';
import { PasskeysPage } from './pages/PasskeysPage';
import { ProjectPage } from './pages/ProjectPage';
import { ProjectsPage } from './pages/ProjectsPage';
import { ReviewPage } from './pages/ReviewPage';
import { RunPage } from './pages/RunPage';
import { parseRoute } from './route';

function subscribe(changed: () => void) {
  window.addEventListener('hashchange', changed);
  return () => {
    window.removeEventListener('hashchange', changed);
  };
}

export function App({ api, session }: { api: Api; session: Session }) {
  const hash = useSyncExternalStore(subscribe, () => window.location.hash);
  const route = parseRoute(hash);
  return (
    <>
      <header>
        <strong>Software factory</strong>
        <nav>
          <a href="#/">Projects</a>
          <a href="#/passkeys">Passkeys</a>
        </nav>
        <span>{session.userName}</span>
        <button type="button" onClick={() => void session.signOut()}>
          Sign out
        </button>
      </header>
      <main key={hash}>
        {route.page === 'projects' && <ProjectsPage api={api} />}
        {route.page === 'project' && <ProjectPage api={api} projectId={route.projectId} />}
        {route.page === 'run' && (
          <RunPage api={api} projectId={route.projectId} runId={route.runId} />
        )}
        {route.page === 'review' && (
          <ReviewPage api={api} projectId={route.projectId} runId={route.runId} />
        )}
        {route.page === 'code' && (
          <CodeReviewPage api={api} projectId={route.projectId} runId={route.runId} />
        )}
        {route.page === 'passkeys' && <PasskeysPage api={api} session={session} />}
      </main>
    </>
  );
}
