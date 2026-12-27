package com.kbi.etl.application.model.result;

import com.kbi.etl.domain.model.DatasetName;
import java.time.Instant;

/** What a client read from a dataset in one minute. */
public record DataAccess(DatasetName dataset, Instant minute, long requests, long records) {}
