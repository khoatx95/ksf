package com.kbi.etl.application.service.ports;

import com.kbi.etl.application.port.out.MartBuilder;
import com.kbi.etl.application.port.out.MartStore;
import com.kbi.etl.application.port.out.Warehouse;
import com.kbi.etl.application.port.out.WarehouseMetrics;

/** What the warehouse needs from outside. */
public record WarehousePorts(
    Warehouse warehouse, MartBuilder builder, MartStore marts, WarehouseMetrics metrics) {}
