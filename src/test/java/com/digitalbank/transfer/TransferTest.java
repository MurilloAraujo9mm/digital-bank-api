package com.digitalbank.transfer;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class TransferTest {

    private static final UUID ANA = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID BRUNO = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @Test
    void keepsAmountInCents() {
        Transfer transfer = new Transfer("key", ANA, BRUNO, new BigDecimal("150"));

        assertThat(transfer.getId()).isNotNull();
        assertThat(transfer.getAmount()).isEqualTo("150.00");
        assertThat(transfer.getCreatedAt()).isNotNull();
    }

    @Test
    void matchesTheSameTransferWhateverTheAmountScale() {
        Transfer transfer = new Transfer("key", ANA, BRUNO, new BigDecimal("150.00"));

        assertThat(transfer.matches(ANA, BRUNO, new BigDecimal("150"))).isTrue();
        assertThat(transfer.matches(ANA, BRUNO, new BigDecimal("150.01"))).isFalse();
        assertThat(transfer.matches(BRUNO, ANA, new BigDecimal("150.00"))).isFalse();
    }

    @Test
    void rejectsSameSourceAndTarget() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Transfer("key", ANA, ANA, BigDecimal.TEN));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-0.01"})
    void rejectsNonPositiveAmount(String amount) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new Transfer("key", ANA, BRUNO, new BigDecimal(amount)));
    }
}
