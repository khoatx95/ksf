package com.kbi.factory.application.service.ports;

import java.time.Duration;

/**
 * How published runs are followed.
 *
 * @param staleAfter how long after a look a pull request is looked at again without any word
 * @param batch the most pull requests one look takes
 */
public record TrackingSettings(Duration staleAfter, int batch) {}
