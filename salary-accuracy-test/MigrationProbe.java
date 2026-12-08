import com.commitwise.bank.BankAccountFileStore;
import com.commitwise.salary.SalaryDetection;
import com.commitwise.salary.SalaryDetectionFileStore;
import com.commitwise.user.AppUserFileStore;
import java.nio.file.*;

public class MigrationProbe {
    public static void main(String[] a) throws Exception {
        Path prod = Paths.get("../backend/data");
        AppUserFileStore users = new AppUserFileStore(prod.toString());
        BankAccountFileStore accounts = new BankAccountFileStore(prod.toString(), users);
        SalaryDetectionFileStore store = new SalaryDetectionFileStore(prod.toString(), accounts);
        System.out.println("records loaded: " + store.count());
        SalaryDetection d = store.findById(1L);
        System.out.println("employer: " + d.getEmployer());
        System.out.println("status: " + d.getStatus());
        System.out.println("incomeType: " + d.getIncomeType());
        System.out.println("nextPayday: " + d.getNextPayday());
        System.out.println("engineEligible today: " + d.isEngineEligible(java.time.LocalDate.now()));
        String after = Files.readString(prod.resolve("salary-detections.txt"));
        System.out.println("file bytes after read-only load: " + after.length());
    }
}
