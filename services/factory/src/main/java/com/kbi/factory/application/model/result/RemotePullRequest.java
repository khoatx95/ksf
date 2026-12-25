package com.kbi.factory.application.model.result;

/** A pull request on the Git host. */
public record RemotePullRequest(int number, String url, boolean open) {}
