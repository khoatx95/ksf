package com.kbi.factory.adapter.out.persistence.entity;

import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.UUID;

/** One role of one member in one project. */
@Embeddable
public record ProjectMemberKey(UUID projectId, String memberSubject, String memberRole)
    implements Serializable {}
