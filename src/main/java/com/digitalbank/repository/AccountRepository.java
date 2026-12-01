package com.digitalbank.repository;

import java.util.Optional;
import java.util.UUID;

import com.digitalbank.entity.Account;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface AccountRepository extends JpaRepository<Account, UUID> {

    /**
     * Loads the account with {@code SELECT ... FOR UPDATE}: other transactions that want to change
     * it wait until the current one ends, and then read the committed balance.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.id = :id")
    Optional<Account> findByIdForUpdate(UUID id);
}
