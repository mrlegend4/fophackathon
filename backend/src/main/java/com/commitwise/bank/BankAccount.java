package com.commitwise.bank;

import com.commitwise.user.AppUser;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "bank_accounts")
public class BankAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private AppUser user;

    private String bankName;

    private String maskedAccountNumber;

    private String accountType;

    protected BankAccount() {
    }

    public BankAccount(AppUser user, String bankName, String maskedAccountNumber, String accountType) {
        this.user = user;
        this.bankName = bankName;
        this.maskedAccountNumber = maskedAccountNumber;
        this.accountType = accountType;
    }

    public Long getId() {
        return id;
    }

    public AppUser getUser() {
        return user;
    }

    public String getBankName() {
        return bankName;
    }

    public String getMaskedAccountNumber() {
        return maskedAccountNumber;
    }

    public String getAccountType() {
        return accountType;
    }
}
