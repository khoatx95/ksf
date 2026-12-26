package com.kbi.etl.bootstrap.properties;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * What the operator decides about sources.
 *
 * @param allowedHosts the hosts that endpoints may name (PRD-015 FR-005)
 */
@ConfigurationProperties("etl.sources")
public record SourceProperties(@DefaultValue List<String> allowedHosts) {}
