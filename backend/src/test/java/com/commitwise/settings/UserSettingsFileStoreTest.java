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
 * The monthly savings goal was removed from the product: legacy 3-field
 * file lines still load (third field ignored) and new writes are 2-field.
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
        store.save(new UserSettings(1L, new BigDecimal("500.00")));

        UserSettings loaded = store.findByUserId(1L);
        assertThat(loaded).isNotNull();
        assertThat(loaded.getMinimumSafetyBuffer()).isEqualByComparingTo(new BigDecimal("500.00"));
        assertThat(loaded.getUserId()).isEqualTo(1L);
    }

    @Test
    void updateExistingSettingsReplacesRecord() {
        UserSettingsFileStore store = store();
        store.save(new UserSettings(1L, new BigDecimal("500")));
        UserSettings existing = store.findByUserId(1L);
        existing.update(new BigDecimal("800"));

        store.save(existing);

        assertThat(store.count()).isEqualTo(1); // replaced, not appended
        UserSettings updated = store.findByUserId(1L);
        assertThat(updated.getMinimumSafetyBuffer()).isEqualByComparingTo(new BigDecimal("800"));
    }

    @Test
    void rejectNegativeBuffer() {
        assertThatThrownBy(() -> new UserSettings(1L, new BigDecimal("-1")))
                .isInstanceOf(InvalidSettingException.class)
                .hasMessageContaining("minimumSafetyBuffer");
        // Update path too.
        UserSettings settings = new UserSettings(1L, new BigDecimal("10"));
        assertThatThrownBy(() -> settings.update(new BigDecimal("-5")))
                .isInstanceOf(InvalidSettingException.class)
                .hasMessageContaining("negative");
    }

    @Test
    void userIsolation() {
        UserSettingsFileStore store = store();
        store.save(new UserSettings(1L, new BigDecimal("500")));
        store.save(new UserSettings(2L, new BigDecimal("900")));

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
        store.save(new UserSettings(1L, new BigDecimal("500.00")));
        store.save(new UserSettings(2L, new BigDecimal("900")));

        // The persisted line layout: 2 fields per user.
        String content = Files.readString(tempDir.resolve("user-settings.txt"));
        assertThat(content).contains("1|500.00");
        assertThat(content).contains("2|900");

        // Simulated restart: a brand-new store over the same files.
        UserSettingsFileStore restarted = store();
        assertThat(restarted.count()).isEqualTo(2);
        assertThat(restarted.findByUserId(1L).getMinimumSafetyBuffer())
                .isEqualByComparingTo(new BigDecimal("500.00"));
        assertThat(restarted.findByUserId(2L).getMinimumSafetyBuffer())
                .isEqualByComparingTo(new BigDecimal("900"));
    }

    @Test
    void legacyThreeFieldLinesStillLoad() throws Exception {
        // Files written before the savings goal was removed carry a third
        // field; it must be accepted and ignored so existing users' files
        // keep loading.
        Files.writeString(tempDir.resolve("user-settings.txt"),
                "1|500.00|300.00\n2|900|\n");
        UserSettingsFileStore store = store();
        assertThat(store.count()).isEqualTo(2);
        assertThat(store.findByUserId(1L).getMinimumSafetyBuffer())
                .isEqualByComparingTo(new BigDecimal("500.00"));
        assertThat(store.findByUserId(2L).getMinimumSafetyBuffer())
                .isEqualByComparingTo(new BigDecimal("900"));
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
        assertThatThrownBy(() -> new UserSettings(null, new BigDecimal("1")))
                .isInstanceOf(InvalidSettingException.class)
                .hasMessageContaining("userId");
    }
}
