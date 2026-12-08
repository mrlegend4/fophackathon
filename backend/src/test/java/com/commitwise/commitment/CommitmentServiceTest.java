package com.commitwise.commitment;

import com.commitwise.bank.BankAccount;
import com.commitwise.bank.BankAccountFileStore;
import com.commitwise.detection.CommitmentDetection;
import com.commitwise.detection.CommitmentDetectionFileStore;
import com.commitwise.exception.CommitmentNotFoundException;
import com.commitwise.exception.CommitmentStateException;
import com.commitwise.transaction.TransactionFileStore;
import com.commitwise.user.AppUser;
import com.commitwise.user.AppUserFileStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CommitmentServiceTest {

    @TempDir
    Path tempDir;

    private CommitmentService commitmentService;
    private CommitmentDetectionFileStore detectionStore;
    private AppUser owner;
    private AppUser stranger;
    private CommitmentDetection detection;

    @BeforeEach
    void setUp() {
        AppUserFileStore users = new AppUserFileStore(tempDir.toString());
        owner = users.save(new AppUser("owner@example.com", "Owner"));
        stranger = users.save(new AppUser("stranger@example.com", "Stranger"));
        BankAccountFileStore accounts = new BankAccountFileStore(tempDir.toString(), users);
        BankAccount account = accounts.save(
                new BankAccount(owner, "Maybank", "**** 1111", "Savings"));
        detectionStore = new CommitmentDetectionFileStore(tempDir.toString(), accounts);
        detection = detectionStore.save(new CommitmentDetection(
                account, "Netflix", CommitmentDetection.Category.SUBSCRIPTIONS,
                new BigDecimal("55.00"), Frequency.MONTHLY,
                LocalDate.now().minusDays(2), LocalDate.now().plusDays(28),
                "Four identical monthly payments.",
                95, new long[] {1, 2, 3}, 3, CommitmentDetection.Status.PENDING_CONFIRMATION));
        CommitmentFileStore commitments =
                new CommitmentFileStore(tempDir.toString(), users, detectionStore);
        commitmentService = new CommitmentService(detectionStore, commitments);
    }

    @Test
    void confirmCreatesActiveCommitmentAndMarksDetection() {
        Commitment commitment = commitmentService.confirm(owner.getId(), detection.getId());

        assertThat(commitment.getMerchant()).isEqualTo("Netflix");
        assertThat(commitment.getAmount()).isEqualByComparingTo(new BigDecimal("55.00"));
        assertThat(detection.getStatus()).isEqualTo(CommitmentDetection.Status.CONFIRMED);
        assertThat(commitmentService.findActive(owner.getId())).hasSize(1);
    }

    @Test
    void confirmTwiceFailsWithConflict() {
        commitmentService.confirm(owner.getId(), detection.getId());

        assertThatThrownBy(() -> commitmentService.confirm(owner.getId(), detection.getId()))
                .isInstanceOf(CommitmentStateException.class)
                .hasMessageContaining("already");
    }

    @Test
    void dismissRemovesFromPendingWithoutDeleting() {
        commitmentService.dismiss(owner.getId(), detection.getId());

        assertThat(detection.getStatus()).isEqualTo(CommitmentDetection.Status.DISMISSED);
        assertThat(commitmentService.findActive(owner.getId())).isEmpty();
        // The original detection record is untouched and reloadable.
        assertThat(detectionStore.findById(detection.getId())).isNotNull();
        assertThat(detectionStore.findByUserAndStatusOrderByDateDesc(
                owner.getId(), CommitmentDetection.Status.PENDING_CONFIRMATION)).isEmpty();
    }

    @Test
    void dismissConfirmedDetectionFails() {
        commitmentService.confirm(owner.getId(), detection.getId());

        assertThatThrownBy(() -> commitmentService.dismiss(owner.getId(), detection.getId()))
                .isInstanceOf(CommitmentStateException.class)
                .hasMessageContaining("confirmed");
    }

    @Test
    void strangerCannotConfirmAnotherUsersDetection() {
        // Ownership check: 404-equivalent for foreign detection IDs.
        assertThatThrownBy(() -> commitmentService.confirm(stranger.getId(), detection.getId()))
                .isInstanceOf(CommitmentNotFoundException.class)
                .hasMessageContaining("not found");
    }

    @Test
    void strangerCannotSeeAnotherUsersCommitment() {
        Commitment commitment = commitmentService.confirm(owner.getId(), detection.getId());

        assertThatThrownBy(() -> commitmentService.findById(stranger.getId(), commitment.getId()))
                .isInstanceOf(CommitmentNotFoundException.class)
                .hasMessageContaining("not found");
    }
}
