package com.digitalbank.entity;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.UUID;

import com.digitalbank.exception.InsufficientBalanceException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

@Entity
@Table(name = "accounts")
public class Account extends BaseEntity {

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal balance;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    protected Account() {
    }

    public Account(String name, BigDecimal initialBalance) {
        super(UUID.randomUUID());
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Account name must not be blank");
        }
        if (initialBalance == null || initialBalance.signum() < 0) {
            throw new IllegalArgumentException("Initial balance must not be negative");
        }
        this.name = name.strip();
        this.balance = toCents(initialBalance);
        this.createdAt = currentTimestamp();
        this.updatedAt = createdAt;
    }

    public void debit(BigDecimal amount) {
        BigDecimal value = toCents(requirePositive(amount));
        if (balance.compareTo(value) < 0) {
            throw new InsufficientBalanceException(getId());
        }
        balance = balance.subtract(value);
    }

    public void credit(BigDecimal amount) {
        balance = balance.add(toCents(requirePositive(amount)));
    }

    @PreUpdate
    void touch() {
        updatedAt = currentTimestamp();
    }

    public String getName() {
        return name;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    private static BigDecimal requirePositive(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Amount must be positive");
        }
        return amount;
    }

    // Amounts are validated to cents at the API boundary; anything finer here is a bug, so fail instead of rounding.
    private static BigDecimal toCents(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }
}
