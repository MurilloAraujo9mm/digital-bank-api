package com.digitalbank.repository;

import java.util.UUID;

import com.digitalbank.entity.Movement;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MovementRepository extends JpaRepository<Movement, UUID> {

    Slice<Movement> findByAccountId(UUID accountId, Pageable pageable);
}
