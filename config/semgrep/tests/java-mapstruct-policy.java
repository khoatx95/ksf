// ruleid: kbi.java.mapstruct-unmapped-target-policy
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.IGNORE)
interface OrderMapper {
    // ruleid: kbi.java.mapstruct-unmapped-target-policy
    @BeanMapping(unmappedTargetPolicy = org.mapstruct.ReportingPolicy.WARN)
    OrderDto toDto(Order order);

    // ok: kbi.java.mapstruct-unmapped-target-policy
    @BeanMapping(unmappedTargetPolicy = ReportingPolicy.ERROR)
    OrderRow toRow(Order order);

    // ok: kbi.java.mapstruct-unmapped-target-policy
    @BeanMapping(unmappedSourcePolicy = ReportingPolicy.IGNORE)
    Order fromRow(OrderRow row);
}

// ruleid: kbi.java.mapstruct-unmapped-target-policy
@org.mapstruct.MapperConfig(unmappedTargetPolicy = IGNORE)
interface SharedConfig {
}

// ok: kbi.java.mapstruct-unmapped-target-policy
@Mapper(config = SharedConfig.class)
interface PaymentMapper {
}

// ok: kbi.java.mapstruct-unmapped-target-policy
@Other(unmappedTargetPolicy = ReportingPolicy.IGNORE)
interface Unrelated {
}
