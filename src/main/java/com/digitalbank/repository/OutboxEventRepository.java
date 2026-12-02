package com.digitalbank.repository;

import java.util.List;
import java.util.UUID;

import com.digitalbank.entity.OutboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.NativeQuery;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

    @NativeQuery("""
            select *
            from outbox_events
            where published_at is null
            order by created_at
            limit :batchSize
            for update skip locked
            """)
    List<OutboxEvent> findUnpublishedForUpdate(int batchSize);
}
