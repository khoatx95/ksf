package com.kbi.factory.application.model.result;

/**
 * A CI check that failed, as the Git host reports it.
 *
 * @param name the name of the check
 * @param reference the host's ID of this run of the check
 * @param url where people read it
 * @param rerunKey what to ask the host to run again; failures that are run again together share it
 */
public record CheckResult(String name, String reference, String url, String rerunKey) {}
