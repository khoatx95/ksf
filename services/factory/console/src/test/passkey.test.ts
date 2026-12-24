import { afterEach, describe, expect, it, vi } from 'vitest';
import { createPasskey, fromBase64Url, signDecision, toBase64Url } from '../passkey';

const bytes = (...values: number[]) => new Uint8Array(values).buffer;

function authenticator(create: unknown, get: unknown) {
  const calls = {
    create: vi.fn().mockResolvedValue(create),
    get: vi.fn().mockResolvedValue(get),
  };
  vi.stubGlobal('navigator', { credentials: calls });
  return calls;
}

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('base64url', () => {
  it('goes both ways without padding', () => {
    expect(toBase64Url(bytes(251, 255, 0, 1))).toBe('-_8AAQ');
    expect([...fromBase64Url('-_8AAQ')]).toEqual([251, 255, 0, 1]);
  });
});

describe('createPasskey', () => {
  const options = {
    challengeId: 'c',
    challenge: 'AQID',
    relyingPartyId: 'localhost',
    userId: 'BAUG',
    excludedCredentialIds: ['Bwg'],
  };

  it('asks for a verified passkey and answers what the factory expects', async () => {
    const calls = authenticator(
      { rawId: bytes(1), response: { clientDataJSON: bytes(2), attestationObject: bytes(3) } },
      null,
    );

    const registration = await createPasskey(options, 'ada', 'laptop');

    expect(registration).toEqual({
      challengeId: 'c',
      name: 'laptop',
      credentialId: 'AQ',
      clientDataJson: 'Ag',
      attestationObject: 'Aw',
    });
    expect(calls.create).toHaveBeenCalledWith({
      publicKey: expect.objectContaining({
        attestation: 'none',
        authenticatorSelection: { userVerification: 'required', residentKey: 'preferred' },
        excludeCredentials: [{ type: 'public-key', id: fromBase64Url('Bwg') }],
      }) as unknown,
    });
  });

  it('fails when the browser creates nothing', async () => {
    authenticator(null, null);

    await expect(createPasskey(options, 'ada', 'laptop')).rejects.toThrow('No passkey');
  });
});

describe('signDecision', () => {
  const options = {
    challengeId: 'c',
    challenge: 'AQID',
    relyingPartyId: 'localhost',
    allowedCredentialIds: ['Bwg'],
  };

  it('signs the challenge with one of the passkeys', async () => {
    const calls = authenticator(null, {
      rawId: bytes(1),
      response: { clientDataJSON: bytes(2), authenticatorData: bytes(3), signature: bytes(4) },
    });

    expect(await signDecision(options)).toEqual({
      credentialId: 'AQ',
      clientDataJson: 'Ag',
      authenticatorData: 'Aw',
      signature: 'BA',
    });
    expect(calls.get).toHaveBeenCalledWith({
      publicKey: expect.objectContaining({
        userVerification: 'required',
        challenge: fromBase64Url('AQID'),
      }) as unknown,
    });
  });

  it('asks for a passkey first', async () => {
    await expect(signDecision({ ...options, allowedCredentialIds: [] })).rejects.toThrow(
      'Add a passkey first',
    );
  });
});
