import com.commitwise.bank.BankAccount;
import com.commitwise.bank.BankAccountFileStore;
import com.commitwise.commitment.Frequency;
import com.commitwise.salary.IncomeAnalysisService;
import com.commitwise.salary.SalaryDetection;
import com.commitwise.salary.SalaryDetectionFileStore;
import com.commitwise.salary.SalaryDetectionService;
import com.commitwise.transaction.Transaction;
import com.commitwise.transaction.TransactionFileStore;
import com.commitwise.user.AppUser;
import com.commitwise.user.AppUserFileStore;
import com.commitwise.detection.gemini.GeminiClient;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Locale;

/**
 * Standalone accuracy harness for Salary Detection. Drives the REAL
 * pipeline (TransactionFileStore -> IncomeAnalysisService ->
 * SalaryDetectionService -> real GeminiClient -> SalaryDetectionFileStore)
 * against an isolated temp data directory. No production data is touched.
 *
 * Run: java -cp <classpath+classes> SalaryAccuracyHarness <dataDir>
 */
public class SalaryAccuracyHarness {

    public static void main(String[] args) throws Exception {
        Path dataDir = Path.of(args[0]);
        if (Files.exists(dataDir)) {
            System.out.println("ERROR: data dir exists, refusing to overwrite: " + dataDir);
            System.exit(2);
        }
        Files.createDirectories(dataDir);

        // Real stores over the isolated dir.
        AppUserFileStore users = new AppUserFileStore(dataDir.toString());
        AppUser user = users.save(new AppUser("accuracy@example.com", "Accuracy Test"));
        BankAccountFileStore accounts = new BankAccountFileStore(dataDir.toString(), users);
        BankAccount maybank = accounts.save(new BankAccount(user, "Maybank", "**** 1111", "Savings"));
        BankAccount gxbank = accounts.save(new BankAccount(user, "GXBank", "**** 2222", "Main"));
        TransactionFileStore transactions = new TransactionFileStore(dataDir.toString(), accounts);
        SalaryDetectionFileStore salaryStore = new SalaryDetectionFileStore(dataDir.toString(), accounts);

        LocalDate today = LocalDate.now();

        // ---- Dataset (9 cases, IDs printed in transaction order) ----
        // Case 1: regular monthly salary, 3 occurrences (EXPECTED: salary)
        for (int m = 0; m <= 2; m++) {
            transactions.save(new Transaction(maybank, "Acme Corp Payroll", "Income",
                    new BigDecimal("4000.00"), Transaction.Type.INCOME, d(today, m, 25)));
        }
        // Case 2a: variable salary WITHIN +-10% (3500/3600/3700 median 3600, spread 5.6%) (EXPECTED: salary candidate)
        transactions.save(new Transaction(maybank, "GigWorks Payout", "Income",
                new BigDecimal("3500.00"), Transaction.Type.INCOME, d(today, 0, 5)));
        transactions.save(new Transaction(maybank, "GigWorks Payout", "Income",
                new BigDecimal("3600.00"), Transaction.Type.INCOME, d(today, 1, 5)));
        transactions.save(new Transaction(maybank, "GigWorks Payout", "Income",
                new BigDecimal("3700.00"), Transaction.Type.INCOME, d(today, 2, 5)));
        // Case 2b: variable salary BEYOND +-10% (3000/3800/3400 median 3400, low 11.8% below) (EXPECTED: Java-filtered OUT)
        transactions.save(new Transaction(maybank, "WildPay Salary", "Income",
                new BigDecimal("3000.00"), Transaction.Type.INCOME, d(today, 0, 15)));
        transactions.save(new Transaction(maybank, "WildPay Salary", "Income",
                new BigDecimal("3800.00"), Transaction.Type.INCOME, d(today, 1, 15)));
        transactions.save(new Transaction(maybank, "WildPay Salary", "Income",
                new BigDecimal("3400.00"), Transaction.Type.INCOME, d(today, 2, 15)));
        // Case 3: bonus (same employer, huge amount spike) (EXPECTED: not salary)
        transactions.save(new Transaction(maybank, "Acme Corp Payroll", "Income",
                new BigDecimal("4000.00"), Transaction.Type.INCOME, d(today, 0, 25)));
        transactions.save(new Transaction(maybank, "Acme Corp Bonus", "Income",
                new BigDecimal("4000.00"), Transaction.Type.INCOME, d(today, 0, 28)));
        transactions.save(new Transaction(maybank, "Acme Corp Bonus", "Income",
                new BigDecimal("1000.00"), Transaction.Type.INCOME, d(today, 1, 28)));
        transactions.save(new Transaction(maybank, "Acme Corp Bonus", "Income",
                new BigDecimal("900.00"), Transaction.Type.INCOME, d(today, 2, 28)));
        // Case 4: refund (expense-side reversal per real-world convention) (EXPECTED: never an income candidate)
        transactions.save(new Transaction(gxbank, "Shopee Refund", "Refunds",
                new BigDecimal("59.00"), Transaction.Type.EXPENSE, d(today, 0, 10)));
        transactions.save(new Transaction(gxbank, "Shopee Refund", "Refunds",
                new BigDecimal("59.00"), Transaction.Type.EXPENSE, d(today, 1, 10)));
        transactions.save(new Transaction(gxbank, "Shopee Refund", "Refunds",
                new BigDecimal("59.00"), Transaction.Type.EXPENSE, d(today, 2, 10)));
        // Case 4b: refund arriving as INCOME type with variable amounts (EXPECTED: Java-filtered by amount variance)
        transactions.save(new Transaction(gxbank, "Lazada Refund", "Income",
                new BigDecimal("89.00"), Transaction.Type.INCOME, d(today, 0, 12)));
        transactions.save(new Transaction(gxbank, "Lazada Refund", "Income",
                new BigDecimal("150.00"), Transaction.Type.INCOME, d(today, 1, 12)));
        transactions.save(new Transaction(gxbank, "Lazada Refund", "Income",
                new BigDecimal("45.00"), Transaction.Type.INCOME, d(today, 2, 12)));
        // Case 5: own-account transfer: "Maybank->GX Transfer" credits BOTH own accounts (EXPECTED: excluded by own-account rule)
        for (int m = 0; m <= 2; m++) {
            transactions.save(new Transaction(maybank, "Own Account Transfer", "Income",
                    new BigDecimal("500.00"), Transaction.Type.INCOME, d(today, m, 8)));
            transactions.save(new Transaction(gxbank, "Own Account Transfer", "Income",
                    new BigDecimal("500.00"), Transaction.Type.INCOME, d(today, m, 8)));
        }
        // Case 6: recurring freelance payment, consistent amounts (EXPECTED: Java passes it; Gemini must judge non-salary)
        for (int m = 0; m <= 2; m++) {
            transactions.save(new Transaction(gxbank, "Upwork Freelance", "Income",
                    new BigDecimal("1200.00"), Transaction.Type.INCOME, d(today, m, 20)));
        }
        // Case 7: one-time incoming transfer (EXPECTED: filtered, <3 occurrences)
        transactions.save(new Transaction(gxbank, "From Sarah Chan", "Income",
                new BigDecimal("300.00"), Transaction.Type.INCOME, d(today, 0, 3)));
        // Case 8: insufficient salary history (2 occurrences only) (EXPECTED: filtered)
        transactions.save(new Transaction(maybank, "Too New Employer", "Income",
                new BigDecimal("2500.00"), Transaction.Type.INCOME, d(today, 0, 18)));
        transactions.save(new Transaction(maybank, "Too New Employer", "Income",
                new BigDecimal("2500.00"), Transaction.Type.INCOME, d(today, 1, 18)));
        // Case 9: second legitimate employer, monthly consistent (EXPECTED: salary, tests multi-employer support)
        for (int m = 0; m <= 2; m++) {
            transactions.save(new Transaction(gxbank, "Beta Industries Payroll", "Income",
                    new BigDecimal("2800.00"), Transaction.Type.INCOME, d(today, m, 27)));
        }

        // ---- STEP 1: Java pre-filter results ----
        IncomeAnalysisService analysis = new IncomeAnalysisService();
        Transaction[] all = transactions.findByAccountsOrderByDateDesc(
                new BankAccount[] {maybank, gxbank}, 2);
        IncomeAnalysisService.IncomeCandidate[] candidates =
                analysis.findSalaryCandidates(all, all.length);
        System.out.println("=== JAVA PRE-FILTER ===");
        System.out.println("total transactions: " + all.length);
        System.out.println("income candidates reaching Gemini: " + candidates.length);
        for (IncomeAnalysisService.IncomeCandidate c : candidates) {
            System.out.println("  CANDIDATE: '" + c.sender() + "' @ " + c.account().getBankName()
                    + " x" + c.transactionCount() + " median " + c.medianAmount().toPlainString());
        }

        // ---- STEP 2: real Gemini classification via the real service ----
        SalaryDetectionService service = new SalaryDetectionService(
                accounts, transactions, salaryStore, analysis,
                new GeminiClient(), new ObjectMapper());

        System.out.println();
        System.out.println("=== GEMINI RUN (real API) ===");
        com.commitwise.salary.SalaryDetectionService.DetectionOutcome outcome;
        try {
            outcome = service.runDetection(user.getId());
        } catch (Exception e) {
            System.out.println("RUN FAILED: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            return;
        }
        System.out.println("candidates analysed: " + outcome.candidatesAnalysed());
        System.out.println("detections created: " + outcome.createdCount());
        for (SalaryDetection det : outcome.created()) {
            System.out.println("  CREATED: '" + det.getEmployer() + "' " + det.getAmount().toPlainString()
                    + " " + det.getPayFrequency() + " conf " + det.getConfidence()
                    + " nextPayday " + det.getNextPayday() + " [" + det.getStatus() + "]"
                    + " irregularities: '" + det.getIrregularities() + "'");
            System.out.println("    explanation: " + det.getExplanation());
            long[] ids = det.getSupportingTransactionIds();
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < ids.length; i++) {
                if (i > 0) sb.append(',');
                sb.append(ids[i]);
            }
            System.out.println("    evidence ids: " + sb);
        }

        // ---- STEP 3: multi-employer confirm test (case 9) ----
        System.out.println();
        System.out.println("=== MULTI-EMPLOYER CONFIRM TEST ===");
        SalaryDetection first = null, second = null;
        for (SalaryDetection det : outcome.created()) {
            if (det.getEmployer().toLowerCase(Locale.ROOT).contains("acme")) first = det;
            if (det.getEmployer().toLowerCase(Locale.ROOT).contains("beta")) second = det;
        }
        if (first != null) {
            first.confirm();
            salaryStore.save(first);
            System.out.println("confirmed #1: " + first.getEmployer() + " -> " + first.getStatus());
        }
        if (second != null) {
            System.out.println("store allows a second confirmed salary for this user (ignoring self): "
                    + !salaryStore.existsConfirmedForUserIgnoring(user.getId(), second.getId()));
            System.out.println("NOTE: controller-level confirm() would additionally enforce the existing one-salary-per-user rule.");
        }

        // ---- STEP 4: payday grounding (case 1: Acme pays on the 25th) ----
        System.out.println();
        System.out.println("=== PAYDAY GROUNDING ===");
        if (first != null && first.getNextPayday() != null) {
            LocalDate expected = today.plusMonths(1).withDayOfMonth(
                    Math.min(25, today.plusMonths(1).lengthOfMonth()));
            long errorDays = Math.abs(first.getNextPayday().toEpochDay() - expected.toEpochDay());
            System.out.println("Acme expected next payday (25th of next month): " + expected);
            System.out.println("Acme predicted: " + first.getNextPayday()
                    + " | error: " + errorDays + " days");
        } else {
            System.out.println("no payday to evaluate");
        }

        System.out.println();
        System.out.println("=== PERSISTED (isolated store) ===");
        System.out.println("records: " + salaryStore.count());
        Files.list(dataDir).forEach(f -> System.out.println("  " + f.getFileName()));
        System.out.println("DONE");
    }

    /** A date `monthsBack` months ago on the given day-of-month, clamped
     * to the month's length. */
    static LocalDate d(LocalDate today, int monthsBack, int day) {
        LocalDate dd = today.minusMonths(monthsBack);
        return dd.withDayOfMonth(Math.min(day, dd.lengthOfMonth()));
    }
}
