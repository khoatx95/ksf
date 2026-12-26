package com.kbi.etl.application.service.ports;

import com.kbi.etl.application.port.out.BronzeFiles;
import com.kbi.etl.application.port.out.LakeDesign;
import com.kbi.etl.application.port.out.LakeStore;
import com.kbi.etl.application.port.out.LakeTables;
import com.kbi.etl.application.port.out.LakehouseMetrics;
import com.kbi.etl.application.port.out.QualityStore;

/** What the transforms need. */
public record LakehousePorts(
    LakeStore lake,
    LakeTables tables,
    LakeDesign design,
    BronzeFiles files,
    LakehouseMetrics metrics,
    QualityStore quality) {}
