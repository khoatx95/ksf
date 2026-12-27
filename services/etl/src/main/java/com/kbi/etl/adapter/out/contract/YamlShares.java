package com.kbi.etl.adapter.out.contract;

import com.kbi.etl.application.port.out.ShareFiles;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.Share;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.core.io.Resource;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads the reviewed files under {@code shares}; the name of a file is that of its share. */
public final class YamlShares implements ShareFiles {

  private final List<Share> shares;

  /** Reads all files once; one that is not valid stops the start. */
  public YamlShares(List<Resource> files, JsonMapper json) {
    this.shares = files.stream().map(file -> read(file, json)).toList();
  }

  @Override
  public List<Share> shares() {
    return shares;
  }

  private static Share read(Resource file, JsonMapper json) {
    JsonNode share;
    try (InputStream in = file.getInputStream()) {
      share = json.valueToTree(new Yaml(new SafeConstructor(new LoaderOptions())).load(in));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return new Share(
        Objects.requireNonNull(file.getFilename()).replaceFirst("\\.yaml$", ""),
        share.required("recipient").asString(),
        share
            .required("datasets")
            .valueStream()
            .map(name -> new DatasetName(name.asString()))
            .collect(Collectors.toSet()),
        share.required("purpose").asString(),
        share.required("owner").asString(),
        YamlDays.day(share.required("starts-on")),
        YamlDays.day(share.required("ends-on")));
  }
}
