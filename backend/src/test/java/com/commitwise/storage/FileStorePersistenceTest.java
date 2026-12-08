package com.commitwise.storage;

import com.commitwise.bank.BankAccount;
import com.commitwise.bank.BankAccountFileStore;
import com.commitwise.commitment.Commitment;
import com.commitwise.commitment.CommitmentFileStore;
import com.commitwise.commitment.Frequency;
import com.commitwise.detection.CommitmentDetection;
import com.commitwise.detection.CommitmentDetectionFileStore;
import com.commitwise.exception.InvalidTransactionException;
import com.commitwise.transaction.Transaction;
import com.commitwise.transaction.TransactionFileStore;
import com.commitwise.user.AppUser;
import com.commitwise.user.AppUserFileStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Array-based storage and text-file persistence: records added to the
 * plain-array stores survive a full "restart" (new store instances over
 * the same files), updates rewrite without data loss, and corrupted
 * lines are skipped rather than fatal.
 */
class FileStorePersistenceTest {

    @TempDir
    Path tempDir;

    private AppUserFileStore users() {
        return new AppUserFileStore(tempDir.toString());
    }

    @Test
    void usersSurviveRestartAndCountTracksArraySize() {
        AppUserFileStore store = users();
        AppUser a = store.save(new AppUser("a@example.com", "A"));
        AppUser b = store.save(new AppUser("b@example.com", "B"));
        assertThat(store.count()).isEqualTo(2);

        // Simulated restart: a brand-new store over the same text files.
        AppUserFileStore restarted = users();
        assertThat(restarted.count()).isEqualTo(2);
        assertThat(restarted.findById(a.getId()).getEmail()).isEqualTo("a@example.com");
        assertThat(restarted.findById(b.getId()).getDisplayName()).isEqualTo("B");

        // Ids keep growing after restart; existing data is preserved.
        AppUser c = restarted.save(new AppUser("c@example.com", "C"));
        assertThat(c.getId()).isGreaterThan(b.getId());
        assertThat(users().count()).isEqualTo(3);
    }

    @Test
    void detectionsAndCommitmentsSurviveRestartWithStatusUpdates() {
        AppUserFileStore userStore = users();
        AppUser user = userStore.save(new AppUser("u@example.com", "U"));
        BankAccountFileStore accountStore =
                new BankAccountFileStore(tempDir.toString(), userStore);
        BankAccount account = accountStore.save(
                new BankAccount(user, "Maybank", "**** 1111", "Savings"));
        TransactionFileStore txStore =
                new TransactionFileStore(tempDir.toString(), accountStore);
        txStore.save(new Transaction(account, "Netflix", "Subscriptions",
                new BigDecimal("55.00"), Transaction.Type.EXPENSE, LocalDate.now().minusDays(2)));
        assertThat(txStore.count()).isEqualTo(1);

        CommitmentDetectionFileStore detectionStore =
                new CommitmentDetectionFileStore(tempDir.toString(), accountStore);
        CommitmentDetection detection = detectionStore.save(new CommitmentDetection(
                account, "Netflix", CommitmentDetection.Category.SUBSCRIPTIONS,
                new BigDecimal("55.00"), Frequency.MONTHLY,
                LocalDate.now().minusDays(2), LocalDate.now().plusDays(28),
                "Three identical monthly payments.", 95,
                new long[] {1L}, 1, CommitmentDetection.Status.PENDING_CONFIRMATION));
        assertThat(detectionStore.count()).isEqualTo(1);

        // Simulated restart reloads everything from the text files.
        CommitmentDetectionFileStore detectionStore2 =
                new CommitmentDetectionFileStore(tempDir.toString(), accountStore);
        CommitmentDetection loaded = detectionStore2.findById(detection.getId());
        assertThat(loaded.getMerchant()).isEqualTo("Netflix");
        assertThat(loaded.getConfidence()).isEqualTo(95);
        assertThat(loaded.getSupportingTransactionIds()).containsExactly(1L);
        assertThat(loaded.getStatus()).isEqualTo(CommitmentDetection.Status.PENDING_CONFIRMATION);

        // Confirm, persist, restart again: state must survive.
        loaded.confirm();
        detectionStore2.save(loaded);

        CommitmentDetectionFileStore detectionStore3 =
                new CommitmentDetectionFileStore(tempDir.toString(), accountStore);
        assertThat(detectionStore3.findById(detection.getId()).getStatus())
                .isEqualTo(CommitmentDetection.Status.CONFIRMED);

        CommitmentFileStore commitmentStore = new CommitmentFileStore(
                tempDir.toString(), userStore, detectionStore3);
        commitmentStore.save(new Commitment(user, loaded));

        CommitmentFileStore commitmentStore2 =
                new CommitmentFileStore(tempDir.toString(), userStore, detectionStore3);
        Commitment[] active = commitmentStore2.findByUserIdOrderByNextDueDateAsc(user.getId());
        assertThat(active).hasSize(1);
        assertThat(active[0].getMerchant()).isEqualTo("Netflix");
        assertThat(active[0].getBankName()).isEqualTo("Maybank");
        assertThat(active[0].getAmount()).isEqualByComparingTo(new BigDecimal("55.00"));
    }

    @Test
    void corruptedRecordsAreSkippedNotFatal() throws Exception {
        AppUserFileStore userStore = users();
        userStore.save(new AppUser("good@example.com", "Good"));
        // Append a corrupt user record (wrong field count).
        Path usersFile = tempDir.resolve("users.txt");
        Files.writeString(usersFile, Files.readString(usersFile) + "not|enough|fields|extra\n");

        AppUserFileStore reloaded = users();
        assertThat(reloaded.count()).isEqualTo(1); // only the valid record

        // Corrupt enum in a detection file must not prevent startup.
        BankAccountFileStore accountStore =
                new BankAccountFileStore(tempDir.toString(), reloaded);
        AppUser user = reloaded.findById(1L);
        BankAccount account = accountStore.save(
                new BankAccount(user, "CIMB", "**** 2", "Current"));
        CommitmentDetectionFileStore detectionStore =
                new CommitmentDetectionFileStore(tempDir.toString(), accountStore);
        detectionStore.save(new CommitmentDetection(
                account, "Spotify", CommitmentDetection.Category.SUBSCRIPTIONS,
                new BigDecimal("22.00"), Frequency.MONTHLY, LocalDate.now(),
                LocalDate.now().plusMonths(1), "ok", 90, new long[0], 0,
                CommitmentDetection.Status.PENDING_CONFIRMATION));
        Path detectionsFile = tempDir.resolve("commitment-detections.txt");
        Files.writeString(detectionsFile, Files.readString(detectionsFile)
                + "999|1|Broken|NOT_A_CATEGORY|10.00|MONTHLY|2026-01-01||x|50||PENDING_CONFIRMATION\n");

        CommitmentDetectionFileStore after =
                new CommitmentDetectionFileStore(tempDir.toString(), accountStore);
        assertThat(after.count()).isEqualTo(1);
    }

    @Test
    void arrayGrowsBeyondInitialCapacity() {
        AppUserFileStore store = users();
        for (int i = 0; i < 50; i++) {
            store.save(new AppUser("user" + i + "@example.com", "User " + i));
        }
        assertThat(store.count()).isEqualTo(50);
        assertThat(users().count()).isEqualTo(50);
    }

    @Test
    void invalidTransactionIsRejectedByCustomException() {
        AppUserFileStore userStore = users();
        AppUser user = userStore.save(new AppUser("x@example.com", "X"));
        BankAccountFileStore accountStore =
                new BankAccountFileStore(tempDir.toString(), userStore);
        BankAccount account = accountStore.save(new BankAccount(user, "Maybank", "**** 3", "S"));
        TransactionFileStore txStore =
                new TransactionFileStore(tempDir.toString(), accountStore);

        assertThatThrownBy(() -> txStore.save(new Transaction(
                account, "", "Cat", new BigDecimal("1"), Transaction.Type.EXPENSE,
                LocalDate.now())))
                .isInstanceOf(InvalidTransactionException.class)
                .hasMessageContaining("merchant");
        assertThat(txStore.count()).isZero();
        assertThat(txStore.save(new Transaction(
                account, "M", "Cat", new BigDecimal("1"), Transaction.Type.EXPENSE,
                LocalDate.now())).getId()).isEqualTo(1L);
    }
}
