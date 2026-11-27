package com.bank.accounts.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HoldRepository extends JpaRepository<HoldEntity, UUID> {
    Optional<HoldEntity> findByIdempotencyKey(UUID idempotencyKey);
}
