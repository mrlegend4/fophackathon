package com.commitwise.admin;

import com.commitwise.storage.TextRecordIO;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Initialization state marker for the Simulator User's auto-initialized
 * dataset, stored as a single-line text file in the configured data
 * directory. States:
 *
 * <ul>
 *   <li>absent — fresh installation or legacy data predating the
 *       marker;</li>
 *   <li>{@code IN_PROGRESS <version>} — an initialization or recovery
 *       started but has not been confirmed complete;</li>
 *   <li>{@code COMPLETE <version>} — the dataset for that version was
 *       built AND validated end-to-end;</li>
 *   <li>{@code EMPTY <version>} — an administrator deliberately cleared
 *       the simulator dataset via Reset Simulator; auto-init must leave
 *       it empty. Never interpreted as fresh installation.</li>
 * </ul>
 *
 * <p>Writes are atomic (temp file + move, the same mechanism every
 * FileStore uses), so the marker itself can never be half-written. A
 * corrupt or unreadable marker is treated as IN_PROGRESS — the safe
 * state that triggers recovery. COMPLETE is written only after the
 * caller has validated the dataset; EMPTY is written only after a full
 * successful deletion. The marker is never deleted: state transitions
 * replace it in place, and recovery does not remove it until the
 * rebuild has succeeded.</p>
 */
@Component
public class SimulatorInitMarker {

    /** The single word written before the dataset build starts. */
    public static final String STATE_IN_PROGRESS = "IN_PROGRESS";
    /** Written only after the dataset is complete AND validated. */
    public static final String STATE_COMPLETE = "COMPLETE";
    /** Written only after a deliberate admin reset cleared everything. */
    public static final String STATE_EMPTY = "EMPTY";
    /** Version of the canonical demo dataset (HEALTHY_FINANCES shape). */
    public static final int DATASET_VERSION = 1;

    private final java.nio.file.Path file;

    public SimulatorInitMarker(@Value("${commitwise.data-dir}") String dataDir) {
        this.file = java.nio.file.Path.of(dataDir, "simulator-init.txt");
    }

    /** The marker's on-disk shape: state word + version. */
    public record Marker(String state, int version) {
    }

    /** Current marker state, or null when absent. A corrupt or
     *  unreadable file reads as IN_PROGRESS (safe recovery trigger). */
    public Marker read() {
        String[] captured = new String[1];
        TextRecordIO.readRecords(file, line -> {
            if (captured[0] == null) {
                captured[0] = line.trim();
            }
        });
        if (captured[0] == null) {
            return null;
        }
        String[] parts = captured[0].split("\\s+");
        String state = parts[0];
        int version = parseVersion(parts);
        if (!STATE_COMPLETE.equals(state) && !STATE_IN_PROGRESS.equals(state)
                && !STATE_EMPTY.equals(state)) {
            // Unknown content: do not trust it as complete or empty.
            return new Marker(STATE_IN_PROGRESS, version);
        }
        return new Marker(state, version);
    }

    /** Atomically writes IN_PROGRESS for the current dataset version. */
    public void writeInProgress() {
        write(STATE_IN_PROGRESS, DATASET_VERSION);
    }

    /** Atomically writes COMPLETE for the current dataset version. */
    public void writeComplete() {
        write(STATE_COMPLETE, DATASET_VERSION);
    }

    /**
     * Atomically writes EMPTY for the current dataset version: the
     * simulator dataset was deliberately cleared by an administrator
     * and must stay empty across restarts.
     */
    public void writeEmpty() {
        write(STATE_EMPTY, DATASET_VERSION);
    }

    private void write(String state, int version) {
        TextRecordIO.writeRecords(file,
                new String[] {state + " " + version}, 1);
    }

    private static int parseVersion(String[] parts) {
        if (parts.length < 2) {
            return 0;
        }
        try {
            return Integer.parseInt(parts[1].trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
