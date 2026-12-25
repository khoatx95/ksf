package com.kbi.factory.application.model.result;

/** A mail to one person. */
public record MailMessage(String recipient, String subject, String text) {}
