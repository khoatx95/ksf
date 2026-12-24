import { useState, type SyntheticEvent } from 'react';
import { ApiError, type Api } from '../api';
import type { Session } from '../auth';
import { createPasskey } from '../passkey';
import { More, Problem, When } from '../ui/elements';
import { useAction, usePages } from '../ui/hooks';

export function PasskeysPage({ api, session }: { api: Api; session: Session }) {
  const passkeys = usePages(api.passkeys);
  const [name, setName] = useState('');
  const [signInNeeded, setSignInNeeded] = useState(false);
  const action = useAction();

  const change = (call: () => Promise<void>) => {
    setSignInNeeded(false);
    action.run(
      async () => {
        await call();
        passkeys.reload();
      },
      (failed) => {
        setSignInNeeded(failed instanceof ApiError && failed.code === 'REAUTHENTICATION_REQUIRED');
      },
    );
  };
  const add = (event: SyntheticEvent) => {
    event.preventDefault();
    change(async () => {
      const options = await api.startRegistration();
      await api.register(await createPasskey(options, session.userName, name));
      setName('');
    });
  };

  return (
    <>
      <h1>Passkeys</h1>
      <p>
        You confirm approvals and rejections with a passkey. Adding or removing one needs a sign-in of
        the last five minutes.
      </p>
      <Problem text={passkeys.error ?? action.error} />
      {signInNeeded && (
        <button type="button" onClick={() => void session.signInAgain()}>
          Sign in again
        </button>
      )}
      <ul>
        {passkeys.items.map((passkey) => (
          <li key={passkey.id}>
            {passkey.name}, added <When time={passkey.createdAt} />{' '}
            <button
              type="button"
              disabled={action.busy}
              onClick={() => {
                change(() => api.removePasskey(passkey.id));
              }}
            >
              Remove {passkey.name}
            </button>
          </li>
        ))}
      </ul>
      <More onClick={passkeys.loadMore} />
      <form onSubmit={add}>
        <label>
          Name of the new passkey
          <input
            value={name}
            required
            maxLength={100}
            onChange={(event) => {
              setName(event.target.value);
            }}
          />
        </label>
        <button type="submit" disabled={action.busy}>
          Add a passkey
        </button>
      </form>
    </>
  );
}
