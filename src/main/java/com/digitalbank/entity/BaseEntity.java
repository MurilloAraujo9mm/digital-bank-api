package com.digitalbank.entity;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

/**
 * Entities get their id when they are created, so it can be referenced before the insert.
 * Implementing {@link Persistable} tells Spring Data that such an entity is still new;
 * otherwise {@code save} would run a select and a merge instead of a plain insert.
 */
@MappedSuperclass
public abstract class BaseEntity implements Persistable<UUID> {

    @Id
    private UUID id;

    @Transient
    private boolean isNew = true;

    protected BaseEntity() {
    }

    protected BaseEntity(UUID id) {
        this.id = Objects.requireNonNull(id, "id");
    }

    @Override
    public UUID getId() {
        return id;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    @PrePersist
    @PostLoad
    void markNotNew() {
        isNew = false;
    }

    /**
     * Current time at the precision PostgreSQL stores, so what is returned right after an insert
     * matches what later reads return.
     */
    protected static Instant currentTimestamp() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}
