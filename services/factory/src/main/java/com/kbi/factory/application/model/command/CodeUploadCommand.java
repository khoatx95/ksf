package com.kbi.factory.application.model.command;

/** The upload that a part belongs to: the submission it will become, and how many parts it has. */
public record CodeUploadCommand(NewSubmissionCommand submission, int total) {}
