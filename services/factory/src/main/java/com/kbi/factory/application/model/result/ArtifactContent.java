package com.kbi.factory.application.model.result;

import com.kbi.factory.domain.model.Artifact;
import com.kbi.factory.domain.model.Content;

/** An artifact with its verified content. */
public record ArtifactContent(Artifact artifact, Content content) {}
