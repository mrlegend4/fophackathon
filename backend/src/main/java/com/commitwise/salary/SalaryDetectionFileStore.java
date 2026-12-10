package com.commitwise.salary;

import com.commitwise.bank.BankAccount;
import com.commitwise.bank.BankAccountFileStore;
import com.commitwise.storage.TextRecordIO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;

/**
 * Plain-array store of salary detections persisted to a text file, exactly
 * like the commitment detection store. Supporting transaction ids are
 * stored in the record as a comma-separated list and exposed as a plain
 * long[] with its own length.
 */
@Component
public class SalaryDetectionFileStore {

    private static final Logger log = LoggerFactory.getLogger(SalaryDetectionFileStore.class);
    private static final int INITIAL_CAPACITY = 16;

    private final Path file;
    private final BankAccountFileStore accounts;
    private final Object lock = new Object();

    private SalaryDetection[] detections = new SalaryDetection[INITIAL_CAPACITY];
    private int detectionCount = 0;
    private long maxId = 0;

    public SalaryDetectionFileStore(
            @Value("${commitwise.data-dir}") String dataDir,
            BankAccountFileStore accounts) {
        this.file = Path.of(dataDir, "salary-detections.txt");
        this.accounts = accounts;
        load();
    }

    /** Maximum confirmed salary records per user (soft cap against junk). */
    static final int MAX_CONFIRMED_SALARIES = 3;

    private void load() {
        TextRecordIO.readRecords(file, line -> {
            // 14 fields is the current layout; a 13-field line is either a
            // legacy record written before incomeType existed (empty or
            // placeholder field 12) or a record written by the current
            // writer. Field 12 is trusted whenever it parses as a real
            // IncomeType; only empty/invalid values fall back to SALARY
            // (the legacy default), so FREELANCE/OTHER records round-trip
            // correctly while every legacy line still loads as SALARY.
            String[] f = TextRecordIO.splitFields(line, 14);
            boolean legacy = false;
            if (f == null) {
                f = TextRecordIO.splitFields(line, 13);
                legacy = true;
            }
            if (f == null) {
                return;
            }
            try {
                long id = Long.parseLong(f[0].trim());
                BankAccount account = accounts.findById(Long.parseLong(f[1].trim()));
                if (account == null) {
                    log.warn("Skipping salary detection {} with unknown account {}", id, f[1]);
                    return;
                }
                long[] txIds = parseIds(f[10]);
                // IncomeType resolution: a 13-field line's field 12 is
                // used when it parses as a real IncomeType (current writer
                // format); empty or unparseable values mean a legacy line
                // and load as SALARY.
                String incomeTypeRaw;
                if (legacy) {
                    incomeTypeRaw = resolveIncomeType(f[12].trim());
                } else {
                    incomeTypeRaw = f[12].trim();
                    if (incomeTypeRaw.isEmpty()) {
                        incomeTypeRaw = SalaryDetection.IncomeType.SALARY.name();
                    }
                }
                SalaryDetection detection = new SalaryDetection(
                        account,
                        TextRecordIO.unescape(f[2]),
                        new BigDecimal(f[3].trim()),
                        SalaryDetection.PayFrequency.valueOf(f[4].trim()),
                        f[5].isBlank() ? null : LocalDate.parse(f[5].trim()),
                        f[6].isBlank() ? null : LocalDate.parse(f[6].trim()),
                        TextRecordIO.unescape(f[7]),
                        Integer.parseInt(f[8].trim()),
                        txIds,
                        txIds.length,
                        TextRecordIO.unescape(f[9]),
                        SalaryDetection.Status.valueOf(f[11].trim()),
                        SalaryDetection.IncomeType.valueOf(incomeTypeRaw));
                // field 12 of the legacy layout carried the own-transfer
                // exclusions placeholder; field 13 of the new layout is
                // incomeType.
                detection.assignId(id);
                addInternal(detection);
            } catch (RuntimeException e) {
                log.warn("Skipping corrupt salary detection record: {}", e.getMessage());
            }
        });
        log.info("Loaded {} salary detections from {}", detectionCount, file);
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

    /**
     * Resolves a 13-field line's field 12 into an IncomeType. A real
     * IncomeType name (current writer format) is used as-is; empty or
     * unparseable values are legacy lines and load as SALARY.
     */
    private static String resolveIncomeType(String raw) {
        if (raw.isEmpty()) {
            return SalaryDetection.IncomeType.SALARY.name();
        }
        for (SalaryDetection.IncomeType type : SalaryDetection.IncomeType.values()) {
            if (type.name().equals(raw)) {
                return raw;
            }
        }
        return SalaryDetection.IncomeType.SALARY.name();
    }

    private void addInternal(SalaryDetection detection) {
        if (detectionCount == detections.length) {
            SalaryDetection[] grown = new SalaryDetection[detections.length * 2];
            System.arraycopy(detections, 0, grown, 0, detections.length);
            detections = grown;
        }
        detections[detectionCount++] = detection;
        if (detection.getId() != null && detection.getId() > maxId) {
            maxId = detection.getId();
        }
    }

    public SalaryDetection save(SalaryDetection detection) {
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

    public SalaryDetection findById(Long id) {
        synchronized (lock) {
            for (int i = 0; i < detectionCount; i++) {
                if (detections[i].getId().equals(id)) {
                    return detections[i];
                }
            }
        }
        return null;
    }

    /** Detections of the user with the given status, latest received date first. */
    public SalaryDetection[] findByUserAndStatusOrderByDateDesc(
            Long userId, SalaryDetection.Status status) {
        SalaryDetection[] result = new SalaryDetection[detectionCount];
        int found = 0;
        synchronized (lock) {
            for (int i = 0; i < detectionCount; i++) {
                SalaryDetection d = detections[i];
                if (d.getStatus() == status
                        && d.getBankAccount().getUser().getId().equals(userId)) {
                    result[found++] = d;
                }
            }
        }
        for (int i = 1; i < found; i++) {
            SalaryDetection key = result[i];
            LocalDate keyDate = key.getLastReceivedDate();
            int j = i - 1;
            while (j >= 0 && (result[j].getLastReceivedDate() == null
                    || (keyDate != null
                        && result[j].getLastReceivedDate().isBefore(keyDate)))) {
                result[j + 1] = result[j];
                j--;
            }
            result[j + 1] = key;
        }
        SalaryDetection[] exact = new SalaryDetection[found];
        System.arraycopy(result, 0, exact, 0, found);
        return exact;
    }

    /** Confirmed salary detections of the user; the only records future
     * financial calculations may read. */
    public SalaryDetection[] findConfirmedByUser(Long userId) {
        return findByUserAndStatusOrderByDateDesc(userId, SalaryDetection.Status.CONFIRMED);
    }

    /**
     * Confirmed SALARY records only (FREELANCE confirmed records are
     * excluded from this query by design). Returns the FULL array â€”
     * stale or same-day paydays are filtered by the engine via
     * {@link SalaryDetection#isEngineEligible}, not here, so stale
     * records stay visible in confirmed data.
     */
    public SalaryDetection[] findConfirmedSalariesByUser(Long userId) {
        SalaryDetection[] confirmed = findConfirmedByUser(userId);
        int salaryCount = 0;
        for (int i = 0; i < confirmed.length; i++) {
            if (confirmed[i].getIncomeType() == SalaryDetection.IncomeType.SALARY) {
                salaryCount++;
            }
        }
        SalaryDetection[] salaries = new SalaryDetection[salaryCount];
        int idx = 0;
        for (int i = 0; i < confirmed.length; i++) {
            if (confirmed[i].getIncomeType() == SalaryDetection.IncomeType.SALARY) {
                salaries[idx++] = confirmed[i];
            }
        }
        return salaries;
    }

    /**
     * Whether the user already has a confirmed salary detection for the
     * same normalized employer, other than the record identified by
     * ignoreId. Confirmed-employer uniqueness is (userId,
     * normalizedEmployer): the same employer's salary cannot be confirmed
     * twice even across different bank accounts, while different
     * employers remain fully supported.
     */
    public boolean existsConfirmedForUserAndEmployerIgnoring(
            Long userId, String employer, Long ignoreId) {
        String normalized = SalaryDetection.normalizeEmployer(employer);
        synchronized (lock) {
            for (int i = 0; i < detectionCount; i++) {
                SalaryDetection d = detections[i];
                if (d.getStatus() == SalaryDetection.Status.CONFIRMED
                        && d.getBankAccount().getUser().getId().equals(userId)
                        && !d.getId().equals(ignoreId)
                        && SalaryDetection.normalizeEmployer(d.getEmployer()).equals(normalized)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Count of confirmed SALARY records for the user. FREELANCE records
     * do not consume SALARY cap slots; OTHER records are never stored.
     * Enforces the soft cap at confirm time. */
    public int countConfirmedSalariesForUser(Long userId) {
        int count = 0;
        synchronized (lock) {
            for (int i = 0; i < detectionCount; i++) {
                SalaryDetection d = detections[i];
                if (d.getStatus() == SalaryDetection.Status.CONFIRMED
                        && d.getIncomeType() == SalaryDetection.IncomeType.SALARY
                        && d.getBankAccount().getUser().getId().equals(userId)) {
                    count++;
                }
            }
        }
        return count;
    }

    /**
     * Duplicate prevention: does any salary detection for this bank account
     * and employer already exist with one of the given statuses? Employer
     * identity uses the shared normalization.
     */
    public boolean existsByAccountAndEmployerWithStatus(
            Long bankAccountId, String employer, SalaryDetection.Status[] statuses) {
        String normalized = SalaryDetection.normalizeEmployer(employer);
        synchronized (lock) {
            for (int i = 0; i < detectionCount; i++) {
                SalaryDetection d = detections[i];
                if (!d.getBankAccount().getId().equals(bankAccountId)) {
                    continue;
                }
                if (!SalaryDetection.normalizeEmployer(d.getEmployer()).equals(normalized)) {
                    continue;
                }
                for (SalaryDetection.Status status : statuses) {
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
     * Deletes every salary detection belonging to the given user â€”
     * simulator reset support. In-place compaction under the store
     * lock, one persist; other users' records preserved byte-for-byte.
     * Returns the number of deleted records.
     */
    public int deleteAllByUserId(Long userId) {
        synchronized (lock) {
            SalaryDetection[] kept = new SalaryDetection[Math.max(1, detectionCount)];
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

    /** Number of salary detections referencing the given account (remove guard). */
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
            SalaryDetection d = detections[i];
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
                    d.getEmployer(),
                    d.getAmount().toPlainString(),
                    d.getPayFrequency().name(),
                    d.getLastReceivedDate() == null ? ""
                            : d.getLastReceivedDate().toString(),
                    d.getNextPayday() == null ? "" : d.getNextPayday().toString(),
                    d.getExplanation(),
                    d.getConfidence().toString(),
                    d.getIrregularities(),
                    idsField.toString(),
                    d.getStatus().name(),
                    d.getIncomeType().name());
        }
        TextRecordIO.writeRecords(file, lines, detectionCount);
    }
}
