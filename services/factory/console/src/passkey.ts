// Passkeys through the browser's WebAuthn API. Binary values travel as base64url.

import type { Assertion, DecisionOptions, Registration, RegistrationOptions } from './api';

export function toBase64Url(buffer: ArrayBuffer): string {
  let binary = '';
  for (const byte of new Uint8Array(buffer)) {
    binary += String.fromCharCode(byte);
  }
  return btoa(binary).replaceAll('+', '-').replaceAll('/', '_').replaceAll('=', '');
}

export function fromBase64Url(text: string): Uint8Array<ArrayBuffer> {
  const binary = atob(text.replaceAll('-', '+').replaceAll('_', '/'));
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes;
}

const credentials = (ids: string[]): PublicKeyCredentialDescriptor[] =>
  ids.map((id) => ({ type: 'public-key', id: fromBase64Url(id) }));

/** Creates a passkey for the signed-in person. */
export async function createPasskey(
  options: RegistrationOptions,
  userName: string,
  passkeyName: string,
): Promise<Registration> {
  const created = (await navigator.credentials.create({
    publicKey: {
      rp: { id: options.relyingPartyId, name: 'Software factory' },
      user: { id: fromBase64Url(options.userId), name: userName, displayName: userName },
      challenge: fromBase64Url(options.challenge),
      pubKeyCredParams: [
        { type: 'public-key', alg: -7 },
        { type: 'public-key', alg: -257 },
      ],
      authenticatorSelection: { userVerification: 'required', residentKey: 'preferred' },
      excludeCredentials: credentials(options.excludedCredentialIds),
      attestation: 'none',
      timeout: 120_000,
    },
  })) as PublicKeyCredential | null;
  if (created === null) {
    throw new Error('No passkey was created');
  }
  const response = created.response as AuthenticatorAttestationResponse;
  return {
    challengeId: options.challengeId,
    name: passkeyName,
    credentialId: toBase64Url(created.rawId),
    clientDataJson: toBase64Url(response.clientDataJSON),
    attestationObject: toBase64Url(response.attestationObject),
  };
}

/** Has the person confirm a decision with one of their passkeys. */
export async function signDecision(options: DecisionOptions): Promise<Assertion> {
  if (options.allowedCredentialIds.length === 0) {
    throw new Error('Add a passkey first: a decision is confirmed with one');
  }
  const signed = (await navigator.credentials.get({
    publicKey: {
      rpId: options.relyingPartyId,
      challenge: fromBase64Url(options.challenge),
      allowCredentials: credentials(options.allowedCredentialIds),
      userVerification: 'required',
      timeout: 120_000,
    },
  })) as PublicKeyCredential | null;
  if (signed === null) {
    throw new Error('The decision was not confirmed');
  }
  const response = signed.response as AuthenticatorAssertionResponse;
  return {
    credentialId: toBase64Url(signed.rawId),
    clientDataJson: toBase64Url(response.clientDataJSON),
    authenticatorData: toBase64Url(response.authenticatorData),
    signature: toBase64Url(response.signature),
  };
}
