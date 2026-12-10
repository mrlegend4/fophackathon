package com.commitwise.commitment;

import com.commitwise.detection.CommitmentDetection;
import com.commitwise.detection.CommitmentDetectionFileStore;
import com.commitwise.storage.TextRecordIO;
import com.commitwise.user.AppUser;
import com.commitwise.user.AppUserFileStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;

/**
 * Plain-array store of user-confirmed commitments persisted to a text
 * file. Records reference their user and detection by id; loading
 * requires those stores to already be populated (component order
 * guarantees this).
 */
@Component
public class CommitmentFileStore {

    private static final Logger log = LoggerFactory.getLogger(CommitmentFileStore.class);
    private static final int INITIAL_CAPACITY = 64;

    private final Path file;
    private final AppUserFileStore users;
    private final CommitmentDetectionFileStore detections;
    private final Object lock = new Object();

    private Commitment[] commitments = new Commitment[INITIAL_CAPACITY];
    private int commitmentCount = 0;
    private long maxId = 0;

    public CommitmentFileStore(
            @Value("${commitwise.data-dir}") String dataDir,
            AppUserFileStore users,
            CommitmentDetectionFileStore detections) {
        this.file = Path.of(dataDir, "commitments.txt");
        this.users = users;
        this.detections = detections;
        load();
    }

    private void load() {
        TextRecordIO.readRecords(file, line -> {
            String[] f = TextRecordIO.splitFields(line, 8);
            if (f == null) {
                return;
            }
            try {
                long id = Long.parseLong(f[0].trim());
                AppUser user = users.findById(Long.parseLong(f[1].trim()));
                CommitmentDetection detection = detections.findById(Long.parseLong(f[2].trim()));
                if (user == null || detection == null) {
                    log.warn("Skipping commitment {} with unknown user or detection", id);
                    return;
                }
                Commitment commitment = new Commitment(id, user, detection,
                        TextRecordIO.unescape(f[3]),
                        TextRecordIO.unescape(f[4]),
                        new BigDecimal(f[5].trim()),
                        Frequency.valueOf(f[6].trim()),
                        f[7].isBlank() ? null : LocalDate.parse(f[7].trim()));
                addInternal(commitment);
            } catch (RuntimeException e) {
                log.warn("Skipping corrupt commitment record: {}", e.getMessage());
            }
        });
        log.info("Loaded {} commitments from {}", commitmentCount, file);
    }

    private void addInternal(Commitment commitment) {
        if (commitmentCount == commitments.length) {
            Commitment[] grown = new Commitment[commitments.length * 2];
            System.arraycopy(commitments, 0, grown, 0, commitments.length);
            commitments = grown;
        }
        commitments[commitmentCount++] = commitment;
        if (commitment.getId() != null && commitment.getId() > maxId) {
            maxId = commitment.getId();
        }
    }

    public Commitment save(Commitment commitment) {
        synchronized (lock) {
            if (commitment.getId() == null) {
                commitment.assignId(++maxId);
            }
            boolean replaced = false;
            for (int i = 0; i < commitmentCount; i++) {
                if (commitments[i].getId().equals(commitment.getId())) {
                    commitments[i] = commitment;
                    replaced = true;
                    break;
                }
            }
            if (!replaced) {
                addInternal(commitment);
            }
            persist();
            return commitment;
        }
    }

    public Commitment findById(Long id) {
        synchronized (lock) {
            for (int i = 0; i < commitmentCount; i++) {
                if (commitments[i].getId().equals(id)) {
                    return commitments[i];
                }
            }
        }
        return null;
    }

    /** Active commitments of one user, next due date first. */
    public Commitment[] findByUserIdOrderByNextDueDateAsc(Long userId) {
        Commitment[] result = new Commitment[commitmentCount];
        int found = 0;
        synchronized (lock) {
            for (int i = 0; i < commitmentCount; i++) {
                if (commitments[i].getUser().getId().equals(userId)) {
                    result[found++] = commitments[i];
                }
            }
        }
        for (int i = 1; i < found; i++) {
            Commitment key = result[i];
            LocalDate keyDate = key.nextDueDate();
            int j = i - 1;
            while (j >= 0 && compareAsc(result[j].nextDueDate(), keyDate) > 0) {
                result[j + 1] = result[j];
                j--;
            }
            result[j + 1] = key;
        }
        Commitment[] exact = new Commitment[found];
        System.arraycopy(result, 0, exact, 0, found);
        return exact;
    }

    private static int compareAsc(LocalDate a, LocalDate b) {
        if (a == null && b == null) {
            return 0;
        }
        if (a == null) {
            return 1;
        }
        if (b == null) {
            return -1;
        }
        return a.compareTo(b);
    }

    public boolean existsByUserIdAndMerchantIgnoreCase(Long userId, String merchant) {
        synchronized (lock) {
            for (int i = 0; i < commitmentCount; i++) {
                if (commitments[i].getUser().getId().equals(userId)
                        && commitments[i].matchesMerchant(merchant)) {
                    return true;
                }
            }
        }
        return false;
    }

    public int count() {
        synchronized (lock) {
            return commitmentCount;
        }
    }

    /**
     * Deletes every commitment belonging to the given user â€” simulator
     * reset support. In-place compaction under the store lock, one
     * persist; other users' records preserved byte-for-byte. Returns
     * the number of deleted records.
     */
    public int deleteAllByUserId(Long userId) {
        synchronized (lock) {
            Commitment[] kept = new Commitment[Math.max(1, commitmentCount)];
            int keptCount = 0;
            int deleted = 0;
            for (int i = 0; i < commitmentCount; i++) {
                if (commitments[i].getUser().getId().equals(userId)) {
                    deleted++;
                } else {
                    kept[keptCount++] = commitments[i];
                }
            }
            commitments = kept;
            commitmentCount = keptCount;
            if (deleted > 0) {
                persist();
            }
            return deleted;
        }
    }

    private void persist() {
        String[] lines = new String[commitmentCount];
        for (int i = 0; i < commitmentCount; i++) {
            Commitment c = commitments[i];
            lines[i] = TextRecordIO.join(
                    c.getId().toString(),
                    c.getUser().getId().toString(),
                    c.getDetection().getId().toString(),
                    c.getMerchant(),
                    c.getBankName(),
                    c.getAmount().toPlainString(),
                    c.getFrequency().name(),
                    c.nextDueDate() == null ? "" : c.nextDueDate().toString());
        }
        TextRecordIO.writeRecords(file, lines, commitmentCount);
    }
}
