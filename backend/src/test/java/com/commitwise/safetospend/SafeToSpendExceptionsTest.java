package com.commitwise.safetospend;

import com.commitwise.exception.CommitWiseException;
import com.commitwise.exception.InvalidPurchaseException;
import com.commitwise.exception.SafeToSpendConfigurationException;
import com.commitwise.exception.SafeToSpendConfigurationException.Reason;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Stage 3a: exception reason/message semantics. */
class SafeToSpendExceptionsTest {

    @Test
    void configurationExceptionCarriesReasonAndMessage() {
        SafeToSpendConfigurationException e = new SafeToSpendConfigurationException(
                Reason.COMMITMENT_SCHEDULE_STALE,
                "Commitment Netflix has an overdue next due date (2026-11-01).");
        assertThat(e.getReason()).isEqualTo(Reason.COMMITMENT_SCHEDULE_STALE);
        assertThat(e.getMessage()).contains("Netflix").contains("overdue");
        // Reason name is the API error code.
        assertThat(e.getReason().name()).isEqualTo("COMMITMENT_SCHEDULE_STALE");
    }

    @Test
    void allSixReasonsExist() {
        Reason[] expected = {
                Reason.SETTINGS_REQUIRED, Reason.NO_CONNECTED_ACCOUNTS,
                Reason.ACCOUNT_BALANCE_MISSING, Reason.INCOME_REQUIRED,
                Reason.PAYDAY_STALE, Reason.COMMITMENT_SCHEDULE_STALE};
        assertThat(Reason.values()).containsExactlyInAnyOrder(expected);
    }

    @Test
    void configurationExceptionRejectsNullReason() {
        assertThatThrownBy(() -> new SafeToSpendConfigurationException(
                null, "message"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("reason");
    }

    @Test
    void exceptionsExtendCommitWiseBase() {
        assertThat(new SafeToSpendConfigurationException(
                Reason.INCOME_REQUIRED, "m")).isInstanceOf(CommitWiseException.class);
        assertThat(new InvalidPurchaseException("m")).isInstanceOf(CommitWiseException.class);
    }

    @Test
    void purchaseExceptionCarriesMessage() {
        InvalidPurchaseException e = new InvalidPurchaseException(
                "Purchase amount must be greater than zero.");
        assertThat(e.getMessage()).isEqualTo("Purchase amount must be greater than zero.");
    }
}
