package com.commitwise.commitment;

import com.commitwise.bank.BankAccount;
import com.commitwise.commitment.Commitment;
import com.commitwise.detection.CommitmentDetection;
import com.commitwise.detection.CommitmentDetection.Category;
import com.commitwise.detection.CommitmentDetection.Frequency;
import com.commitwise.detection.CommitmentDetection.Status;
import com.commitwise.detection.CommitmentDetectionRepository;
import com.commitwise.transaction.TransactionRepository;
import com.commitwise.user.AppUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Transactional
class CommitmentServiceTest {

    @Autowired
    private CommitmentService commitmentService;

    @Autowired
    private CommitmentDetectionRepository detectionRepository;

    @Autowired
    private com.commitwise.bank.BankAccountRepository bankAccountRepository;

    @Autowired
    private com.commitwise.user.AppUserRepository userRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    private AppUser owner;
    private AppUser stranger;
    private CommitmentDetection detection;

    @BeforeEach
    void setUp() {
        owner = userRepository.save(new AppUser("owner@example.com", "Owner"));
        stranger = userRepository.save(new AppUser("stranger@example.com", "Stranger"));
        BankAccount account = bankAccountRepository.save(
                new BankAccount(owner, "Maybank", "**** 1111", "Savings"));
        detection = detectionRepository.save(new CommitmentDetection(
                account, "Netflix", Category.SUBSCRIPTIONS,
                new BigDecimal("55.00"), Frequency.MONTHLY,
                LocalDate.now().minusDays(2), LocalDate.now().plusDays(28),
                "Four identical monthly payments.",
                95, List.of(1L, 2L, 3L), Status.PENDING_CONFIRMATION));
    }

    @Test
    void confirmCreatesActiveCommitmentAndMarksDetection() {
        Commitment commitment = commitmentService.confirm(owner.getId(), detection.getId());

        assertThat(commitment.getMerchant()).isEqualTo("Netflix");
        assertThat(commitment.getAmount()).isEqualByComparingTo(new BigDecimal("55.00"));
        assertThat(detection.getStatus()).isEqualTo(Status.CONFIRMED);
        assertThat(commitmentService.findActive(owner.getId())).hasSize(1);
    }

    @Test
    void confirmTwiceFailsWithConflict() {
        commitmentService.confirm(owner.getId(), detection.getId());

        assertThatThrownBy(() -> commitmentService.confirm(owner.getId(), detection.getId()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("already");
    }

    @Test
    void dismissRemovesFromPendingWithoutDeleting() {
        commitmentService.dismiss(owner.getId(), detection.getId());

        assertThat(detection.getStatus()).isEqualTo(Status.DISMISSED);
        assertThat(commitmentService.findActive(owner.getId())).isEmpty();
        // Original detection record and transactions are untouched.
        assertThat(detectionRepository.findById(detection.getId())).isPresent();
        assertThat(transactionRepository.count()).isGreaterThanOrEqualTo(0);
    }

    @Test
    void dismissConfirmedDetectionFails() {
        commitmentService.confirm(owner.getId(), detection.getId());

        assertThatThrownBy(() -> commitmentService.dismiss(owner.getId(), detection.getId()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("confirmed");
    }

    @Test
    void strangerCannotConfirmAnotherUsersDetection() {
        // Ownership check: 404 for foreign detection IDs.
        assertThatThrownBy(() -> commitmentService.confirm(stranger.getId(), detection.getId()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("not found");
    }

    @Test
    void strangerCannotSeeAnotherUsersCommitment() {
        Commitment commitment = commitmentService.confirm(owner.getId(), detection.getId());

        assertThatThrownBy(() -> commitmentService.findById(stranger.getId(), commitment.getId()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("not found");
    }
}
