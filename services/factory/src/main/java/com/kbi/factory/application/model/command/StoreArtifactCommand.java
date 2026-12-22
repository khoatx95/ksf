package com.kbi.factory.application.model.command;

import com.kbi.factory.domain.model.ArtifactKind;
import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.ProjectId;

/** The wish to store an artifact of a project. */
public record StoreArtifactCommand(ProjectId projectId, ArtifactKind kind, Content content) {}
