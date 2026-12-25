package com.kbi.factory.application.model.result;

/**
 * A pull request as the Git host has it now.
 *
 * @param number its number
 * @param url where people read it
 * @param open whether it is neither merged nor closed
 * @param merged whether it was merged
 * @param head the commit its branch has, or had when it ended
 */
public record RemotePullRequest(
    int number, String url, boolean open, boolean merged, String head) {}
