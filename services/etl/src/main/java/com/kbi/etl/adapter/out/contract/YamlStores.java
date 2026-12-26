package com.kbi.etl.adapter.out.contract;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.springframework.core.io.Resource;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** Reads {@code stores.yaml}, which declares every store that data of datasets can be in. */
public final class YamlStores {

  private YamlStores() {}

  /**
   * The names of the stores whose module is on.
   *
   * @param isOn whether the feature with the name is on
   */
  public static Set<String> declared(Resource file, Predicate<String> isOn) {
    try (InputStream in = file.getInputStream()) {
      Map<String, Map<String, Map<String, String>>> document =
          new Yaml(new SafeConstructor(new LoaderOptions())).load(in);
      return Objects.requireNonNull(document.get("stores")).entrySet().stream()
          .filter(store -> isOn.test(Objects.requireNonNull(store.getValue().get("module"))))
          .map(Map.Entry::getKey)
          .collect(Collectors.toSet());
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
