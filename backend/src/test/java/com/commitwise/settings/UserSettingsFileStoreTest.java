package com.commitwise.settings;

import com.commitwise.exception.InvalidSettingException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * UserSettings store and model tests: save/retrieve, updates, validation,
 * isolation, persistence-and-reload, and the missing-settings state.
 */
class UserSettingsFileStoreTest {

    @TempDir
    Path tempDir;

    private UserSettingsFileStore store() {
        return new UserSettingsFileStore(tempDir.toString());
    }

    @Test
    void saveAndRetrieveMinimumSafetyBuffer() {
        UserSettingsFileStore store = store();
        store.save(new UserSettings(1L, new BigDecimal("500.00"), null));

        UserSettings loaded = store.findByUserId(1L);
        assertThat(loaded).isNotNull();
        assertThat(loaded.getMinimumSafetyBuffer()).isEqualByComparingTo(new BigDecimal("500.00"));
        // Optional goal absent.
        assertThat(loaded.getMonthlySavingsGoal()).isNull();
        assertThat(loaded.getUserId()).isEqualTo(1L);
    }

    @Test
    void saveWithoutMonthlySavingsGoal() {
        UserSettingsFileStore store = store();
        store.save(new UserSettings(7L, new BigDecimal("100"), null));

        assertThat(store.findByUserId(7L).getMonthlySavingsGoal()).isNull();
    }

    @Test
    void updateExistingSettingsReplacesRecord() {
        UserSettingsFileStore store = store();
        store.save(new UserSettings(1L, new BigDecimal("500"), null));
        UserSettings existing = store.findByUserId(1L);
        existing.update(new BigDecimal("800"), new BigDecimal("300"));

        store.save(existing);

        assertThat(store.count()).isEqualTo(1); // replaced, not appended
        UserSettings updated = store.findByUserId(1L);
        assertThat(updated.getMinimumSafetyBuffer()).isEqualByComparingTo(new BigDecimal("800"));
        assertThat(updated.getMonthlySavingsGoal()).isEqualByComparingTo(new BigDecimal("300"));
    }

    @Test
    void rejectNegativeBuffer() {
        assertThatThrownBy(() -> new UserSettings(1L, new BigDecimal("-1"), null))
                .isInstanceOf(InvalidSettingException.class)
                .hasMessageContaining("minimumSafetyBuffer");
        // Update path too.
        UserSettings settings = new UserSettings(1L, new BigDecimal("10"), null);
        assertThatThrownBy(() -> settings.update(new BigDecimal("-5"), null))
                .isInstanceOf(InvalidSettingException.class)
                .hasMessageContaining("negative");
    }

    @Test
    void rejectNegativeMonthlySavingsGoal() {
        assertThatThrownBy(() -> new UserSettings(1L, new BigDecimal("10"), new BigDecimal("-20")))
                .isInstanceOf(InvalidSettingException.class)
                .hasMessageContaining("monthlySavingsGoal");
    }

    @Test
    void userIsolation() {
        UserSettingsFileStore store = store();
        store.save(new UserSettings(1L, new BigDecimal("500"), new BigDecimal("100")));
        store.save(new UserSettings(2L, new BigDecimal("900"), null));

        UserSettings user1 = store.findByUserId(1L);
        UserSettings user2 = store.findByUserId(2L);
        assertThat(user1.getMinimumSafetyBuffer()).isEqualByComparingTo(new BigDecimal("500"));
        assertThat(user2.getMinimumSafetyBuffer()).isEqualByComparingTo(new BigDecimal("900"));
        // Each user sees only their own record.
        assertThat(store.findByUserId(3L)).isNull();
    }

    @Test
    void persistenceAndReload() throws Exception {
        UserSettingsFileStore store = store();
        store.save(new UserSettings(1L, new BigDecimal("500.00"), new BigDecimal("300.00")));
        store.save(new UserSettings(2L, new BigDecimal("900"), null));

        // The persisted line layout.
        String content = Files.readString(tempDir.resolve("user-settings.txt"));
        assertThat(content).contains("1|500.00|300.00");
        assertThat(content).contains("2|900|");

        // Simulated restart: a brand-new store over the same files.
        UserSettingsFileStore restarted = store();
        assertThat(restarted.count()).isEqualTo(2);
        assertThat(restarted.findByUserId(1L).getMinimumSafetyBuffer())
                .isEqualByComparingTo(new BigDecimal("500.00"));
        assertThat(restarted.findByUserId(1L).getMonthlySavingsGoal())
                .isEqualByComparingTo(new BigDecimal("300.00"));
        assertThat(restarted.findByUserId(2L).getMonthlySavingsGoal()).isNull();
    }

    @Test
    void missingSettingsReturnsNull() {
        UserSettingsFileStore store = store();
        assertThat(store.findByUserId(99L)).isNull();
        assertThat(store.count()).isZero();
        assertThat(Files.exists(tempDir.resolve("user-settings.txt"))).isFalse();
    }

    @Test
    void corruptRecordsAreSkippedNotFatal() throws Exception {
        Files.writeString(tempDir.resolve("user-settings.txt"),
                "1|500|\nnot-a-number|broken|\n");
        UserSettingsFileStore store = store();
        assertThat(store.count()).isEqualTo(1);
        assertThat(store.findByUserId(1L).getMinimumSafetyBuffer())
                .isEqualByComparingTo(new BigDecimal("500"));
    }

    @Test
    void nullUserIdRejected() {
        assertThatThrownBy(() -> new UserSettings(null, new BigDecimal("1"), null))
                .isInstanceOf(InvalidSettingException.class)
                .hasMessageContaining("userId");
    }
}
