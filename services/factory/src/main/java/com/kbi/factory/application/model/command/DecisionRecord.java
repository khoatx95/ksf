package com.kbi.factory.application.model.command;

import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.DecisionBinding;
import com.kbi.factory.domain.model.DesignRevision;
import java.time.Instant;

/**
 * One confirmed decision with its evidence: what was signed, the signature and the public key that
 * verifies it, so the confirmation can be checked again later.
 */
public record DecisionRecord(
    DecisionBinding binding,
    DesignRevision design,
    String decidedBy,
    Instant decidedAt,
    PasskeyAssertion assertion,
    Content publicKey) {}
