package com.commitwise.detection;

import com.commitwise.bank.BankAccount;
import com.commitwise.bank.BankAccountFileStore;
import com.commitwise.commitment.Frequency;
import com.commitwise.storage.TextRecordIO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;

/**
 * Plain-array store of AI-detected commitments persisted to a text file.
 * Supporting transaction ids are stored inside the record as a
 * comma-separated list, and exposed as a plain long[] with its own
 * length.
 */
@Component
public class CommitmentDetectionFileStore {

    private static final Logger log = LoggerFactory.getLogger(CommitmentDetectionFileStore.class);
    private static final int INITIAL_CAPACITY = 64;

    private final Path file;
    private final BankAccountFileStore accounts;
    private final Object lock = new Object();

    private CommitmentDetection[] detections = new CommitmentDetection[INITIAL_CAPACITY];
    private int detectionCount = 0;
    private long maxId = 0;

    public CommitmentDetectionFileStore(
            @Value("${commitwise.data-dir}") String dataDir,
            BankAccountFileStore accounts) {
        this.file = Path.of(dataDir, "commitment-detections.txt");
        this.accounts = accounts;
        load();
    }

    private void load() {
        TextRecordIO.readRecords(file, line -> {
            String[] f = TextRecordIO.splitFields(line, 12);
            if (f == null) {
                return;
            }
            try {
                long id = Long.parseLong(f[0].trim());
                BankAccount account = accounts.findById(Long.parseLong(f[1].trim()));
                if (account == null) {
                    log.warn("Skipping detection {} with unknown account {}", id, f[1]);
                    return;
                }
                long[] txIds = parseIds(f[10]);
                CommitmentDetection detection = new CommitmentDetection(
                        account,
                        TextRecordIO.unescape(f[2]),
                        CommitmentDetection.Category.valueOf(f[3].trim()),
                        new BigDecimal(f[4].trim()),
                        Frequency.valueOf(f[5].trim()),
                        LocalDate.parse(f[6].trim()),
                        f[7].isBlank() ? null : LocalDate.parse(f[7].trim()),
                        TextRecordIO.unescape(f[8]),
                        Integer.parseInt(f[9].trim()),
                        txIds,
                        txIds.length,
                        CommitmentDetection.Status.valueOf(f[11].trim()));
                detection.assignId(id);
                addInternal(detection);
            } catch (RuntimeException e) {
                log.warn("Skipping corrupt detection record: {}", e.getMessage());
            }
        });
        log.info("Loaded {} detections from {}", detectionCount, file);
    }

    private static long[] parseIds(String field) {
        if (field == null || field.isBlank()) {
            return new long[0];
        }
        String[] parts = field.split(",");
        long[] ids = new long[parts.length];
        int count = 0;
        for (String part : parts) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                ids[count++] = Long.parseLong(trimmed);
            }
        }
        long[] exact = new long[count];
        System.arraycopy(ids, 0, exact, 0, count);
        return exact;
    }

    private void addInternal(CommitmentDetection detection) {
        if (detectionCount == detections.length) {
            CommitmentDetection[] grown = new CommitmentDetection[detections.length * 2];
            System.arraycopy(detections, 0, grown, 0, detections.length);
            detections = grown;
        }
        detections[detectionCount++] = detection;
        if (detection.getId() != null && detection.getId() > maxId) {
            maxId = detection.getId();
        }
    }

    public CommitmentDetection save(CommitmentDetection detection) {
        synchronized (lock) {
            if (detection.getId() == null) {
                detection.assignId(++maxId);
            }
            boolean replaced = false;
            for (int i = 0; i < detectionCount; i++) {
                if (detections[i].getId().equals(detection.getId())) {
                    detections[i] = detection;
                    replaced = true;
                    break;
                }
            }
            if (!replaced) {
                addInternal(detection);
            }
            persist();
            return detection;
        }
    }

    public CommitmentDetection findById(Long id) {
        synchronized (lock) {
            for (int i = 0; i < detectionCount; i++) {
                if (detections[i].getId().equals(id)) {
                    return detections[i];
                }
            }
        }
        return null;
    }

    /** All detections of the user with the given status, latest detected date first. */
    public CommitmentDetection[] findByUserAndStatusOrderByDateDesc(
            Long userId, CommitmentDetection.Status status) {
        CommitmentDetection[] result = new CommitmentDetection[detectionCount];
        int found = 0;
        synchronized (lock) {
            for (int i = 0; i < detectionCount; i++) {
                CommitmentDetection d = detections[i];
                if (d.getStatus() == status
                        && d.getBankAccount().getUser().getId().equals(userId)) {
                    result[found++] = d;
                }
            }
        }
        for (int i = 1; i < found; i++) {
            CommitmentDetection key = result[i];
            LocalDate keyDate = key.getLastDetectedPaymentDate();
            int j = i - 1;
            while (j >= 0 && (result[j].getLastDetectedPaymentDate() == null
                    || (keyDate != null
                        && result[j].getLastDetectedPaymentDate().isBefore(keyDate)))) {
                result[j + 1] = result[j];
                j--;
            }
            result[j + 1] = key;
        }
        CommitmentDetection[] exact = new CommitmentDetection[found];
        System.arraycopy(result, 0, exact, 0, found);
        return exact;
    }

    /**
     * Duplicate prevention: does any detection for this bank account and
     * merchant already exist with one of the given statuses?
     */
    public boolean existsByAccountAndMerchantWithStatus(
            Long bankAccountId, String merchant, CommitmentDetection.Status[] statuses) {
        synchronized (lock) {
            for (int i = 0; i < detectionCount; i++) {
                CommitmentDetection d = detections[i];
                if (!d.getBankAccount().getId().equals(bankAccountId)) {
                    continue;
                }
                if (!d.matchesMerchant(merchant)) {
                    continue;
                }
                for (CommitmentDetection.Status status : statuses) {
                    if (d.getStatus() == status) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public int count() {
        synchronized (lock) {
            return detectionCount;
        }
    }

    /**
     * Deletes every detection belonging to the given user â€” simulator
     * reset support. In-place compaction under the store lock, one
     * persist; other users' records preserved byte-for-byte. Returns
     * the number of deleted records.
     */
    public int deleteAllByUserId(Long userId) {
        synchronized (lock) {
            CommitmentDetection[] kept = new CommitmentDetection[Math.max(1, detectionCount)];
            int keptCount = 0;
            int deleted = 0;
            for (int i = 0; i < detectionCount; i++) {
                if (detections[i].getBankAccount().getUser().getId().equals(userId)) {
                    deleted++;
                } else {
                    kept[keptCount++] = detections[i];
                }
            }
            detections = kept;
            detectionCount = keptCount;
            if (deleted > 0) {
                persist();
            }
            return deleted;
        }
    }

    /** Number of detections referencing the given account (remove guard). */
    public int countByAccountId(Long accountId) {
        int count = 0;
        synchronized (lock) {
            for (int i = 0; i < detectionCount; i++) {
                if (detections[i].getBankAccount().getId().equals(accountId)) {
                    count++;
                }
            }
        }
        return count;
    }

    private void persist() {
        String[] lines = new String[detectionCount];
        for (int i = 0; i < detectionCount; i++) {
            CommitmentDetection d = detections[i];
            long[] ids = d.getSupportingTransactionIds();
            StringBuilder idsField = new StringBuilder();
            for (int j = 0; j < ids.length; j++) {
                if (j > 0) {
                    idsField.append(',');
                }
                idsField.append(ids[j]);
            }
            lines[i] = TextRecordIO.join(
                    d.getId().toString(),
                    d.getBankAccount().getId().toString(),
                    d.getMerchant(),
                    d.getCategory().name(),
                    d.getEstimatedAmount().toPlainString(),
                    d.getEstimatedFrequency().name(),
                    d.getLastDetectedPaymentDate() == null ? ""
                            : d.getLastDetectedPaymentDate().toString(),
                    d.getNextEstimatedPaymentDate() == null ? ""
                            : d.getNextEstimatedPaymentDate().toString(),
                    d.getExplanation(),
                    d.getConfidence().toString(),
                    idsField.toString(),
                    d.getStatus().name());
        }
        TextRecordIO.writeRecords(file, lines, detectionCount);
    }
}
