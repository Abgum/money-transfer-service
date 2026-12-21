package com.moneytransfer.account;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface AccountRepository extends JpaRepository<Account, UUID> {

    /**
     * SELECT ... FOR UPDATE. Rows are always locked in id order: when transfers from A to B and from B to A
     * run at the same time, both ask for the same row first, so they cannot deadlock.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.id in :ids order by a.id")
    List<Account> findAllForUpdate(Collection<UUID> ids);

    /**
     * Reads only the id and loads no entity. A loaded entity would stay in the Hibernate persistence context, and
     * the query after the lock would return its stale balance instead of the current one from the database.
     */
    @Query("select a.id from Account a where a.iban = :iban")
    Optional<UUID> findIdByIban(String iban);

    // The owner comes from the same query. Without the EntityGraph there would be one extra query per account (N+1).
    @EntityGraph(attributePaths = "owner")
    Optional<Account> findWithOwnerById(UUID id);

    @EntityGraph(attributePaths = "owner")
    List<Account> findByOwnerSubjectOrderByIban(String subject);

    @EntityGraph(attributePaths = "owner")
    Page<Account> findByType(AccountType type, Pageable pageable);
}
