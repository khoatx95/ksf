package com.kbi.factory.application.model.result;

import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.InputVersion;

/** One input version with its content. */
public record InputContent(InputVersion version, Content content) {}
