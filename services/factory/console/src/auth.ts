// Sign-in at Keycloak with the authorization code flow and PKCE. Tokens are kept in memory only: a
// reload goes to the provider again, which answers at once while its session lasts.

import { InMemoryWebStorage, UserManager, WebStorageStateStore } from 'oidc-client-ts';

export interface Session {
  /** The name to show and to give a new passkey. */
  userName: string;
  token: () => Promise<string>;
  /** Asks the provider for the password again, which adding and removing passkeys need. */
  signInAgain: () => Promise<void>;
  signOut: () => Promise<void>;
}

/** The session of the signed-in person; undefined while the browser leaves for the provider. */
export async function signIn(): Promise<Session | undefined> {
  const response = await fetch('/console/config.json');
  if (!response.ok) {
    throw new Error('The console is not available');
  }
  const config = (await response.json()) as { issuer: string; clientId: string };
  const address = `${window.location.origin}/console/`;
  const users = new UserManager({
    authority: config.issuer,
    client_id: config.clientId,
    redirect_uri: address,
    post_logout_redirect_uri: address,
    response_type: 'code',
    scope: 'openid',
    userStore: new WebStorageStateStore({ store: new InMemoryWebStorage() }),
  });
  const leave = (prompt?: string) =>
    users.signinRedirect({
      state: { returnTo: window.location.hash },
      ...(prompt === undefined ? {} : { prompt }),
    });

  const query = new URLSearchParams(window.location.search);
  if (!query.has('code') && !query.has('error')) {
    await leave();
    return undefined;
  }
  const signedIn = await users.signinRedirectCallback();
  const { returnTo } = (signedIn.state ?? {}) as { returnTo?: string };
  window.history.replaceState(null, '', `/console/${returnTo ?? ''}`);

  return {
    userName: signedIn.profile.preferred_username ?? signedIn.profile.sub,
    token: async () => {
      let user = await users.getUser();
      if (user === null || user.expired === true) {
        user = await users.signinSilent();
      }
      if (user === null) {
        await leave();
        throw new Error('Signing in again');
      }
      return user.access_token;
    },
    signInAgain: () => leave('login'),
    signOut: () => users.signoutRedirect(),
  };
}
