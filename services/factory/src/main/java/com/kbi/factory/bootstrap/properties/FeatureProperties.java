package com.kbi.factory.bootstrap.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Feature flags, off unless set (DEC-013 K11 Q13d). */
@ConfigurationProperties("factory.features")
public record FeatureProperties(
    @DefaultValue("false") boolean projects,
    @DefaultValue("false") boolean specs,
    @DefaultValue("false") boolean runs,
    @DefaultValue("false") boolean mcp,
    @DefaultValue("false") boolean designStages,
    @DefaultValue("false") boolean console,
    @DefaultValue("false") boolean scaffolding,
    @DefaultValue("false") boolean codeSubmission,
    @DefaultValue("false") boolean sandbox,
    @DefaultValue("false") boolean review,
    @DefaultValue("false") boolean codeApproval,
    @DefaultValue("false") boolean publish,
    @DefaultValue("false") boolean webhooks,
    @DefaultValue("false") boolean brownfield) {}
