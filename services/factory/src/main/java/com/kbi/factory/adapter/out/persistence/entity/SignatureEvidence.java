package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Embeddable;

/** The columns of {@code run_decision} that prove who decided: the passkey's signature. */
@Embeddable
public class SignatureEvidence {

  private byte[] credentialId;
  private byte[] clientData;
  private byte[] authenticatorData;
  private byte[] signature;
  private byte[] publicKey;

  /** For JPA, which fills the fields after construction. */
  protected SignatureEvidence() {
    this(new byte[0], new byte[0], new byte[0], new byte[0], new byte[0]);
  }

  /** What the authenticator answered, with the public key that verified it. */
  public SignatureEvidence(
      byte[] credentialId,
      byte[] clientData,
      byte[] authenticatorData,
      byte[] signature,
      byte[] publicKey) {
    this.credentialId = credentialId;
    this.clientData = clientData;
    this.authenticatorData = authenticatorData;
    this.signature = signature;
    this.publicKey = publicKey;
  }

  public byte[] getCredentialId() {
    return credentialId;
  }

  public byte[] getClientData() {
    return clientData;
  }

  public byte[] getAuthenticatorData() {
    return authenticatorData;
  }

  public byte[] getSignature() {
    return signature;
  }

  public byte[] getPublicKey() {
    return publicKey;
  }
}
