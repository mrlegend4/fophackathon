package com.commitwise.commitment;

import com.commitwise.bank.BankAccount;
import com.commitwise.detection.CommitmentDetection;
import com.commitwise.exception.InvalidCommitmentException;
import com.commitwise.user.AppUser;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Inheritance and polymorphism: both subclasses must behave correctly
 * when treated as the abstract RecurringObligation. */
class RecurringObligationInheritanceTest {

    private final AppUser user = new AppUser("u@example.com", "U");
    private final BankAccount account =
            new BankAccount(user, "Maybank", "**** 1111", "Savings");

    private CommitmentDetection pendingDetection() {
        return new CommitmentDetection(
                account, "Netflix", CommitmentDetection.Category.SUBSCRIPTIONS,
                new BigDecimal("55.00"), Frequency.MONTHLY,
                LocalDate.now().minusDays(2), LocalDate.now().plusDays(28),
                "Recurring", 95, new long[] {1, 2, 3}, 3,
                CommitmentDetection.Status.PENDING_CONFIRMATION);
    }

    @Test
    void sameOverriddenMethodBehavesDifferentlyPerSubclass() {
        RecurringObligation detection = pendingDetection();
        RecurringObligation commitment = new Commitment(user, pendingDetection());

        // Polymorphic dispatch: same call, subclass-specific answers.
        assertThat(detection.isActive()).isFalse();          // pending detection
        assertThat(commitment.isActive()).isTrue();          // confirmed commitment
        assertThat(detection.statusLabel()).isEqualTo("DETECTION_PENDING_CONFIRMATION");
        assertThat(commitment.statusLabel()).isEqualTo("ACTIVE_COMMITMENT");
        assertThat(detection.describe()).contains("DETECTION_PENDING_CONFIRMATION");
        assertThat(commitment.describe()).contains("ACTIVE_COMMITMENT");
        assertThat(detection.nextDueDate()).isEqualTo(commitment.nextDueDate());
    }

    @Test
    void detectionStatusChangeFlipsActivePolymorphically() {
        CommitmentDetection detection = pendingDetection();
        assertThat(detection.isActive()).isFalse();
        detection.confirm();
        assertThat(detection.isActive()).isTrue();
        assertThat(detection.statusLabel()).isEqualTo("DETECTION_CONFIRMED");
        detection.dismiss();
        assertThat(detection.statusLabel()).isEqualTo("DETECTION_DISMISSED");
    }

    @Test
    void baseClassMerchantMatchingIsSharedByBothSubclasses() {
        RecurringObligation detection = pendingDetection();
        RecurringObligation commitment = new Commitment(user, pendingDetection());

        assertThat(detection.matchesMerchant("  NETFLIX ")).isTrue();
        assertThat(commitment.matchesMerchant("netflix")).isTrue();
        assertThat(detection.matchesMerchant("Spotify")).isFalse();
        assertThat(commitment.matchesMerchant(null)).isFalse();
    }

    @Test
    void parentValidationRejectsInvalidDataForEverySubclass() {
        assertThatThrownBy(() -> new CommitmentDetection(
                account, " ", CommitmentDetection.Category.OTHER,
                new BigDecimal("1"), Frequency.MONTHLY, LocalDate.now(), null,
                "", 0, new long[0], 0, CommitmentDetection.Status.PENDING_CONFIRMATION))
                .isInstanceOf(InvalidCommitmentException.class)
                .hasMessageContaining("merchant");
        assertThatThrownBy(() -> new Commitment(
                null, pendingDetection()))
                .isInstanceOf(InvalidCommitmentException.class)
                .hasMessageContaining("user");
    }
}
