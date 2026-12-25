package com.kbi.factory.application.service.ports;

import com.kbi.factory.application.port.out.CodeDecisionStore;
import com.kbi.factory.application.port.out.ContentDigester;
import com.kbi.factory.application.port.out.GitHost;
import com.kbi.factory.application.port.out.MainStore;
import com.kbi.factory.application.port.out.ProjectStore;
import com.kbi.factory.application.port.out.PublicationStore;
import com.kbi.factory.application.port.out.PublishMetrics;
import com.kbi.factory.application.port.out.PullRequestHost;
import com.kbi.factory.application.port.out.SubmissionReader;

/** What publishing a run needs beside its code. */
public record PublishPorts(
    GitHost git,
    PullRequestHost pulls,
    PublicationStore publications,
    SubmissionReader submissions,
    CodeDecisionStore decisions,
    ContentDigester digester,
    PublishMetrics metrics,
    ProjectStore projects,
    MainStore main) {}
