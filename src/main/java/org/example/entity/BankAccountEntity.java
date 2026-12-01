package org.example.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * userId identifies the original applicant; the owners collection includes all joint holders.
 * Ownership is unidirectional so UserEntity does not need a reverse account collection.
 */
@Entity
@Table(name = "bank_accounts")
public class BankAccountEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private long userId;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal balance;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AccountStatus status;

    // Keep user records out of accidental account JSON.
    // No cascade is configured: saving/deleting an account must not save/delete its user records.
    @JsonIgnore
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "bank_account_owners",
            joinColumns = @JoinColumn(name = "account_id"),
            inverseJoinColumns = @JoinColumn(name = "user_id"))
    private Set<UserEntity> owners = new LinkedHashSet<>();

    /** Required by JPA when loading rows. */
    protected BankAccountEntity() {
    }

    /** Retained for existing callers/tests; this constructor does not populate ownership links. */
    public BankAccountEntity(long id, long userId, BigDecimal balance, AccountStatus status) {
        this.id = id > 0 ? id : null;
        this.userId = userId;
        this.balance = balance;
        this.status = status;
    }

    public BankAccountEntity(UserEntity applicant) {
        this(0, applicant.getId(), new BigDecimal("0.00"), AccountStatus.PENDING);
        owners.add(applicant);
    }

    /** Preserves the service contract's primitive ID: 0 means the account has not received a database ID. */
    public long getId() { return id == null ? 0 : id; }

    /** Original applicant; all current account owners are stored in bank_account_owners. */
    public long getUserId() { return userId; }
    public BigDecimal getBalance() { return balance; }
    public AccountStatus getStatus() { return status; }

    public void addOwner(UserEntity owner) { owners.add(owner); }
    public void setBalance(BigDecimal balance) { this.balance = balance; }
    public void setStatus(AccountStatus status) { this.status = status; }
}
