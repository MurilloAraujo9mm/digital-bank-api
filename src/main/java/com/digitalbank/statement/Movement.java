package com.digitalbank.statement;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.digitalbank.account.Account;
import com.digitalbank.shared.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/**
 * One line of an account statement. It keeps the balance right after the movement, so a
 * statement can be read without summing the account's whole history.
 */
@Entity
@Table(name = "movements")
public class Movement extends BaseEntity {

    @Column(nullable = false, updatable = false)
    private UUID accountId;

    @Column(nullable = false, updatable = false)
    private UUID transferId;

    @Column(nullable = false, updatable = false)
    private UUID counterpartyAccountId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 10)
    private MovementType type;

    @Column(nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, updatable = false, precision = 19, scale = 2)
    private BigDecimal balanceAfter;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    protected Movement() {
    }

    private Movement(MovementType type, Account account, Account counterparty, UUID transferId, BigDecimal amount) {
        super(UUID.randomUUID());
        this.accountId = account.getId();
        this.transferId = transferId;
        this.counterpartyAccountId = counterparty.getId();
        this.type = type;
        this.amount = amount;
        this.balanceAfter = account.getBalance();
        this.createdAt = currentTimestamp();
    }

    /**
     * Records money leaving {@code account}; call it after the account was debited.
     */
    public static Movement debit(Account account, Account counterparty, UUID transferId, BigDecimal amount) {
        return new Movement(MovementType.DEBIT, account, counterparty, transferId, amount);
    }

    /**
     * Records money entering {@code account}; call it after the account was credited.
     */
    public static Movement credit(Account account, Account counterparty, UUID transferId, BigDecimal amount) {
        return new Movement(MovementType.CREDIT, account, counterparty, transferId, amount);
    }

    public UUID getAccountId() {
        return accountId;
    }

    public UUID getTransferId() {
        return transferId;
    }

    public UUID getCounterpartyAccountId() {
        return counterpartyAccountId;
    }

    public MovementType getType() {
        return type;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public BigDecimal getBalanceAfter() {
        return balanceAfter;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
