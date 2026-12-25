package com.kbi.factory.application.model.command;

/** A pull request of the branch {@code head} into {@code main}. */
public record PullRequestCommand(String head, String title, String body) {}
