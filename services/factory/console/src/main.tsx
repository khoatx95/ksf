import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { createApi } from './api';
import { App } from './App';
import { signIn } from './auth';
import './styles.css';

const element = document.getElementById('root');
if (element === null) {
  throw new Error('The page has no root element');
}
const root = createRoot(element);

signIn().then(
  (session) => {
    if (session !== undefined) {
      root.render(
        <StrictMode>
          <App api={createApi(session.token)} session={session} />
        </StrictMode>,
      );
    }
  },
  (error: unknown) => {
    root.render(<p role="alert">{error instanceof Error ? error.message : 'Sign-in failed'}</p>);
  },
);
