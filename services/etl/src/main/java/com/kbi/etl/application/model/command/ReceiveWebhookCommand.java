package com.kbi.etl.application.model.command;

import com.kbi.etl.domain.model.WebhookSignature;

/** A webhook: who sent it, how it is signed, and its body as received. */
public record ReceiveWebhookCommand(String source, WebhookSignature signature, String body) {}
