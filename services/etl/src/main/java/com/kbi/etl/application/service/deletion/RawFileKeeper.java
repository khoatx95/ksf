package com.kbi.etl.application.service.deletion;

import com.kbi.etl.application.model.command.ErasureTask;
import com.kbi.etl.application.model.result.StoredObject;
import com.kbi.etl.application.port.out.LakeDesign;
import com.kbi.etl.application.port.out.LakeStore;
import com.kbi.etl.application.port.out.SourceStore;
import com.kbi.etl.application.service.deletion.RunFileEraser.Search;
import com.kbi.etl.application.service.deletion.StoreKeeper.Erased;
import com.kbi.etl.application.service.ports.LakehousePorts;
import com.kbi.etl.application.service.ports.LoadPorts;
import com.kbi.etl.domain.model.DatasetName;
import com.kbi.etl.domain.model.LakeDataset;
import com.kbi.etl.domain.model.Person;
import com.kbi.etl.domain.model.Source;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Deletes from the files of extractions, as they were received. */
public final class RawFileKeeper implements StoreKeeper {

  private static final Pattern DAY = Pattern.compile("/dt=(\\d{4}-\\d{2}-\\d{2})/");
  private static final String RAW = "raw/source=";

  /** What the steps of a run note until it ends; an abandoned run leaves it. */
  private static final String WORK = "work/";

  private final LakeStore lake;
  private final SourceStore sources;
  private final LakeDesign design;
  private final RunFileEraser eraser;
  private final Duration retention;

  /** Keeps the files for the retention. */
  public RawFileKeeper(LakehousePorts ports, LoadPorts inputs, Duration retention) {
    this.lake = ports.lake();
    this.sources = inputs.sources();
    this.design = ports.design();
    this.eraser = new RunFileEraser(ports.lake(), inputs.documents());
    this.retention = retention;
  }

  @Override
  public String store() {
    return "raw-files";
  }

  @Override
  public long expire(Instant now, boolean isDeleting) {
    LocalDate oldest = LocalDate.ofInstant(now.minus(retention), ZoneOffset.UTC);
    LocalDate today = LocalDate.ofInstant(now, ZoneOffset.UTC);
    List<String> old = new ArrayList<>();
    for (String key : lake.list(RAW)) {
      Matcher day = DAY.matcher(key);
      if (day.find() && LocalDate.parse(day.group(1)).isBefore(oldest)) {
        old.add(key);
      }
    }
    lake.objects(WORK).stream()
        .filter(object -> object.modifiedAt().isBefore(now.minus(retention)))
        .map(StoredObject::key)
        .forEach(old::add);
    sources(dataset -> dataset.care().isRetired(today)).keySet().stream()
        .flatMap(source -> lake.list(RAW + source + "/").stream())
        .filter(key -> !old.contains(key))
        .toList()
        .forEach(old::add);
    if (isDeleting) {
      old.forEach(lake::delete);
    }
    return old.size();
  }

  /** The sources of the datasets that the test finds, with their dataset. */
  private Map<String, LakeDataset> sources(Predicate<LakeDataset> test) {
    Map<DatasetName, LakeDataset> datasets =
        design.datasets().stream()
            .filter(test)
            .collect(Collectors.toMap(LakeDataset::name, dataset -> dataset));
    Map<String, LakeDataset> found = new TreeMap<>();
    if (datasets.isEmpty()) {
      return found;
    }
    for (Source source : sources.list(Integer.MAX_VALUE, null)) {
      LakeDataset dataset = datasets.get(source.definition().dataset());
      if (dataset != null) {
        found.put(source.name().value(), dataset);
      }
    }
    return found;
  }

  @Override
  public Erased erase(ErasureTask task, boolean isDeleting) {
    Person person = task.person();
    long records = 0;
    boolean isClean = true;
    for (Map.Entry<String, LakeDataset> source :
        sources(dataset -> dataset.care().persons().containsKey(person.kind())).entrySet()) {
      String column = Objects.requireNonNull(source.getValue().care().persons().get(person.kind()));
      Erased erased =
          eraser.erase(
              RAW + source.getKey() + "/",
              new Search(column, person.identifier(), task.at(), isDeleting));
      records += erased.records();
      isClean &= erased.isClean();
    }
    return new Erased(records, isClean && records == 0);
  }
}
