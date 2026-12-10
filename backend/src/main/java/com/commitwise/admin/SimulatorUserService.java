package com.commitwise.admin;

import com.commitwise.user.AppUser;
import com.commitwise.user.AppUserFileStore;
import org.springframework.stereotype.Service;

/**
 * Idempotent server-side resolution of the dedicated simulator user.
 * The user is identified by its fixed email (simulator@commitwise.local)
 * and looked up (or created via the store's atomic find-or-create) on
 * every call — the id is never hardcoded and never taken from a client
 * request. The simulator AppUser itself survives simulator reset; only
 * its financial records are cleared.
 */
@Service
public class SimulatorUserService {

    public static final String SIMULATOR_EMAIL = "simulator@commitwise.local";
    public static final String SIMULATOR_DISPLAY_NAME = "Simulator User";

    private final AppUserFileStore users;

    public SimulatorUserService(AppUserFileStore users) {
        this.users = users;
    }

    /**
     * The simulator user id. Thread-safe and idempotent: the underlying
     * store find-or-create runs inside the store lock, so concurrent
     * callers receive the same id and no duplicates can be created.
     */
    public Long requireSimulatorUserId() {
        AppUser simulator = users.findOrSaveByEmail(
                SIMULATOR_EMAIL, SIMULATOR_DISPLAY_NAME);
        return simulator.getId();
    }

    /** Whether the simulator user record exists yet. */
    public boolean exists() {
        return users.findById(requireSimulatorUserId()) != null;
    }
}
