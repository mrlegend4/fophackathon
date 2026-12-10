package com.commitwise.settings;

import com.commitwise.storage.TextRecordIO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.nio.file.Path;

/**
 * Plain-array store of per-user settings persisted to a text file, exactly
 * like the other stores: pipe-delimited lines, atomic writes, corrupt
 * records skipped with a warning. One line per user: userId|buffer
 * (empty buffer = not set). Legacy 3-field lines (userId|buffer|goal)
 * written before the savings goal was removed still load: the third
 * field is accepted and ignored, so existing files never break.
 */
@Component
public class UserSettingsFileStore {

    private static final Logger log = LoggerFactory.getLogger(UserSettingsFileStore.class);
    private static final int INITIAL_CAPACITY = 16;

    private final Path file;
    private final Object lock = new Object();

    private UserSettings[] settings = new UserSettings[INITIAL_CAPACITY];
    private int settingsCount = 0;

    public UserSettingsFileStore(@Value("${commitwise.data-dir}") String dataDir) {
        this.file = Path.of(dataDir, "user-settings.txt");
        load();
    }

    private void load() {
        TextRecordIO.readRecords(file, line -> {
            // Current format: 2 fields. Legacy format: 3 fields (the
            // removed monthly savings goal as the third) — accepted and
            // ignored so old files keep loading unchanged.
            String[] f = TextRecordIO.splitFields(line, 2);
            if (f == null) {
                f = TextRecordIO.splitFields(line, 3);
            }
            if (f == null) {
                return;
            }
            try {
                Long userId = Long.parseLong(f[0].trim());
                BigDecimal buffer = f[1].isBlank() ? null : new BigDecimal(f[1].trim());
                UserSettings loaded = UserSettings.load(userId, buffer);
                addInternal(loaded);
            } catch (RuntimeException e) {
                log.warn("Skipping corrupt user settings record: {}", e.getMessage());
            }
        });
        log.info("Loaded {} user settings from {}", settingsCount, file);
    }

    private void addInternal(UserSettings setting) {
        if (settingsCount == settings.length) {
            UserSettings[] grown = new UserSettings[settings.length * 2];
            System.arraycopy(settings, 0, grown, 0, settings.length);
            settings = grown;
        }
        settings[settingsCount++] = setting;
    }

    /** Saves (creating or replacing) the settings for the user. */
    public UserSettings save(UserSettings setting) {
        synchronized (lock) {
            boolean replaced = false;
            for (int i = 0; i < settingsCount; i++) {
                if (settings[i].getUserId().equals(setting.getUserId())) {
                    settings[i] = setting;
                    replaced = true;
                    break;
                }
            }
            if (!replaced) {
                addInternal(setting);
            }
            persist();
            return setting;
        }
    }

    /** The user's settings, or null when none exist yet. */
    public UserSettings findByUserId(Long userId) {
        synchronized (lock) {
            for (int i = 0; i < settingsCount; i++) {
                if (settings[i].getUserId().equals(userId)) {
                    return settings[i];
                }
            }
        }
        return null;
    }

    public int count() {
        synchronized (lock) {
            return settingsCount;
        }
    }

    /**
     * Deletes the settings row for the given user â€” simulator reset
     * support. Other users' settings preserved byte-for-byte. Returns
     * true when a row was removed.
     */
    public boolean deleteByUserId(Long userId) {
        synchronized (lock) {
            UserSettings[] kept = new UserSettings[Math.max(1, settingsCount)];
            int keptCount = 0;
            boolean deleted = false;
            for (int i = 0; i < settingsCount; i++) {
                if (settings[i].getUserId().equals(userId)) {
                    deleted = true;
                } else {
                    kept[keptCount++] = settings[i];
                }
            }
            settings = kept;
            settingsCount = keptCount;
            if (deleted) {
                persist();
            }
            return deleted;
        }
    }

    private void persist() {
        String[] lines = new String[settingsCount];
        for (int i = 0; i < settingsCount; i++) {
            UserSettings s = settings[i];
            lines[i] = TextRecordIO.join(
                    s.getUserId().toString(),
                    s.getMinimumSafetyBuffer() == null ? ""
                            : s.getMinimumSafetyBuffer().toPlainString());
        }
        TextRecordIO.writeRecords(file, lines, settingsCount);
    }
}
