package com.digitalbank.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import com.digitalbank.exception.InsufficientBalanceException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccountTest {

    @Test
    void opensWithIdAndBalanceInCents() {
        Account account = new Account("  Ana Souza ", new BigDecimal("100"));

        assertThat(account.getId()).isNotNull();
        assertThat(account.isNew()).isTrue();
        assertThat(account.getName()).isEqualTo("Ana Souza");
        assertThat(account.getBalance()).isEqualTo("100.00");
    }

    @Test
    void recordsOpeningTimeInMicroseconds() {
        Instant before = Instant.now().truncatedTo(ChronoUnit.MICROS);

        Account account = new Account("Ana Souza", BigDecimal.TEN);

        assertThat(account.getCreatedAt())
                .isBetween(before, Instant.now())
                .isEqualTo(account.getCreatedAt().truncatedTo(ChronoUnit.MICROS))
                .isEqualTo(account.getUpdatedAt());
    }

    @Test
    void canOpenWithZeroBalance() {
        assertThat(new Account("Ana Souza", BigDecimal.ZERO).getBalance()).isEqualTo("0.00");
    }

    @Test
    void rejectsNegativeInitialBalance() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Account("Ana Souza", new BigDecimal("-0.01")))
                .withMessage("Initial balance must not be negative");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void rejectsBlankName(String name) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Account(name, BigDecimal.TEN))
                .withMessage("Account name must not be blank");
    }

    @Test
    void creditAddsToBalance() {
        Account account = new Account("Ana Souza", new BigDecimal("100.00"));

        account.credit(new BigDecimal("25.50"));

        assertThat(account.getBalance()).isEqualTo("125.50");
    }

    @Test
    void debitSubtractsFromBalance() {
        Account account = new Account("Ana Souza", new BigDecimal("100.00"));

        account.debit(new BigDecimal("40.25"));

        assertThat(account.getBalance()).isEqualTo("59.75");
    }

    @Test
    void debitCanUseTheWholeBalance() {
        Account account = new Account("Ana Souza", new BigDecimal("100.00"));

        account.debit(new BigDecimal("100"));

        assertThat(account.getBalance()).isEqualTo("0.00");
    }

    @Test
    void debitBeyondBalanceIsRejectedAndKeepsBalance() {
        Account account = new Account("Ana Souza", new BigDecimal("100.00"));

        assertThatThrownBy(() -> account.debit(new BigDecimal("100.01")))
                .isInstanceOf(InsufficientBalanceException.class)
                .hasMessage("Account %s does not have enough balance for this operation.", account.getId());
        assertThat(account.getBalance()).isEqualTo("100.00");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "0.00", "-10.00"})
    void rejectsNonPositiveAmounts(String amount) {
        Account account = new Account("Ana Souza", new BigDecimal("100.00"));

        assertThatIllegalArgumentException().isThrownBy(() -> account.debit(new BigDecimal(amount)));
        assertThatIllegalArgumentException().isThrownBy(() -> account.credit(new BigDecimal(amount)));
        assertThat(account.getBalance()).isEqualTo("100.00");
    }

    @Test
    void rejectsFractionsOfACent() {
        Account account = new Account("Ana Souza", new BigDecimal("100.00"));

        assertThatThrownBy(() -> account.credit(new BigDecimal("0.001"))).isInstanceOf(ArithmeticException.class);
        assertThat(account.getBalance()).isEqualTo("100.00");
    }
}
