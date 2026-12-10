package com.commitwise.user;

import com.commitwise.storage.TextRecordIO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.file.Path;

/**
 * Plain-array store of users persisted to a text file. The array grows
 * by doubling when full; a separate int counter tracks the live count.
 */
@Component
public class AppUserFileStore {

    private static final Logger log = LoggerFactory.getLogger(AppUserFileStore.class);
    private static final int INITIAL_CAPACITY = 16;

    private final Path file;
    private final Object lock = new Object();

    private AppUser[] users = new AppUser[INITIAL_CAPACITY];
    private int userCount = 0;
    private long maxId = 0;

    public AppUserFileStore(@Value("${commitwise.data-dir}") String dataDir) {
        this.file = Path.of(dataDir, "users.txt");
        load();
    }

    private void load() {
        TextRecordIO.readRecords(file, line -> {
            String[] f = TextRecordIO.splitFields(line, 3);
            if (f == null) {
                return;
            }
            try {
                long id = Long.parseLong(f[0].trim());
                AppUser user = new AppUser(TextRecordIO.unescape(f[1]), TextRecordIO.unescape(f[2]));
                user.assignId(id);
                addInternal(user);
            } catch (RuntimeException e) {
                log.warn("Skipping corrupt user record: {}", e.getMessage());
            }
        });
        log.info("Loaded {} users from {}", userCount, file);
    }

    private void addInternal(AppUser user) {
        if (userCount == users.length) {
            AppUser[] grown = new AppUser[users.length * 2];
            System.arraycopy(users, 0, grown, 0, users.length);
            users = grown;
        }
        users[userCount++] = user;
        if (user.getId() != null && user.getId() > maxId) {
            maxId = user.getId();
        }
    }

    public AppUser save(AppUser user) {
        synchronized (lock) {
            if (user.getId() == null) {
                user.assignId(++maxId);
            }
            boolean replaced = false;
            for (int i = 0; i < userCount; i++) {
                if (users[i].getId().equals(user.getId())) {
                    users[i] = user;
                    replaced = true;
                    break;
                }
            }
            if (!replaced) {
                addInternal(user);
            }
            persist();
            return user;
        }
    }

    public AppUser findById(Long id) {
        synchronized (lock) {
            for (int i = 0; i < userCount; i++) {
                if (users[i].getId().equals(id)) {
                    return users[i];
                }
            }
        }
        return null;
    }

    /**
     * Atomic find-or-create by email: returns the existing user with the
     * exact email when one exists, otherwise creates and persists a new
     * user with a store-assigned id. Both the lookup and the creation
     * happen inside the store lock, so concurrent callers can never
     * create duplicates. Used by the admin simulator to resolve its
     * dedicated user idempotently; never trusts a client-supplied id.
     */
    public AppUser findOrSaveByEmail(String email, String displayName) {
        if (email == null || email.isBlank()) {
            throw new InvalidUserException("email must not be blank");
        }
        synchronized (lock) {
            for (int i = 0; i < userCount; i++) {
                if (users[i].getEmail().equals(email)) {
                    return users[i];
                }
            }
            AppUser created = new AppUser(email, displayName);
            created.assignId(++maxId);
            addInternal(created);
            persist();
            return created;
        }
    }

    public boolean isEmpty() {
        synchronized (lock) {
            return userCount == 0;
        }
    }

    public int count() {
        synchronized (lock) {
            return userCount;
        }
    }

    private void persist() {
        String[] lines = new String[userCount];
        for (int i = 0; i < userCount; i++) {
            lines[i] = TextRecordIO.join(
                    users[i].getId().toString(),
                    users[i].getEmail(),
                    users[i].getDisplayName());
        }
        TextRecordIO.writeRecords(file, lines, userCount);
    }
}
