package com.tally.infrastructure.persistence;

import com.tally.domain.Account;
import com.tally.domain.AccountType;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountRepository extends JpaRepository<Account, UUID> {

    /** SELECT ... FOR UPDATE. Callers must lock multiple accounts in a globally consistent order. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.id = :id")
    Optional<Account> findByIdForUpdate(@Param("id") UUID id);

    Page<Account> findByOwnerAndType(String owner, AccountType type, Pageable pageable);

    Page<Account> findByType(AccountType type, Pageable pageable);

    Optional<Account> findFirstByTypeAndCurrency(AccountType type, String currency);

    @Query("select a.owner from Account a where a.id = :id")
    Optional<String> findOwnerById(@Param("id") UUID id);

    @Query("select coalesce(sum(a.balance), 0) from Account a where a.currency = :currency")
    java.math.BigDecimal sumBalancesByCurrency(@Param("currency") String currency);
}
