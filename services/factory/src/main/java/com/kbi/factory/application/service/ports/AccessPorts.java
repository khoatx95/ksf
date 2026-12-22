package com.kbi.factory.application.service.ports;

import com.kbi.factory.application.port.out.ProjectMetrics;
import com.kbi.factory.application.port.out.ProjectStore;

/** What a use case needs to decide who may do what. */
public record AccessPorts(ProjectStore projects, ProjectMetrics metrics) {}
