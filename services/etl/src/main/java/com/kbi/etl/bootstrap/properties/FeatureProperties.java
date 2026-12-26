package com.kbi.etl.bootstrap.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Feature flags, off unless set (DEC-013 K11 Q13d). Each container turns its modules on. */
@ConfigurationProperties("etl.features")
public record FeatureProperties(
    @DefaultValue("false") boolean sourceRegistry, @DefaultValue("false") boolean dataQuality) {}
