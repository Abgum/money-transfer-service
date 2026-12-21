package com.moneytransfer.transfer;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TransferRepository extends JpaRepository<Transfer, UUID> {

    @EntityGraph(attributePaths = {"fromAccount.owner", "toAccount.owner"})
    Optional<Transfer> findWithAccountsById(UUID id);
}
