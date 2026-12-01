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

/** Maps accounts and their joint owners without adding a reverse collection to UserEntity. */
@Entity
@Table(name = "bank_accounts")
public class AccountEntity {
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

    // Ownership is stored in the existing join table. Saving/deleting accounts must not cascade to users.
    @JsonIgnore
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "bank_account_owners",
            joinColumns = @JoinColumn(name = "account_id"),
            inverseJoinColumns = @JoinColumn(name = "user_id"))
    private Set<UserEntity> owners = new LinkedHashSet<>();

    protected AccountEntity() {
    }

    public AccountEntity(long id, long userId, BigDecimal balance, AccountStatus status) {
        this.id = id > 0 ? id : null;
        this.userId = userId;
        this.balance = balance;
        this.status = status;
    }

    /** Creates a pending application with the applicant as its first owner. */
    public AccountEntity(UserEntity applicant) {
        this(0, applicant.getId(), new BigDecimal("0.00"), AccountStatus.PENDING);
        owners.add(applicant);
    }

    public long getId() { return id == null ? 0 : id; }

    /** Original applicant; all current account owners are stored in bank_account_owners. */
    public long getUserId() { return userId; }
    public BigDecimal getBalance() { return balance; }
    public AccountStatus getStatus() { return status; }

    public void addOwner(UserEntity owner) { owners.add(owner); }
    public void setBalance(BigDecimal balance) { this.balance = balance; }
    public void setStatus(AccountStatus status) { this.status = status; }
}
