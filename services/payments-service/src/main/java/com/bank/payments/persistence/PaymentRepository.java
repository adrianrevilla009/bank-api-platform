package com.bank.payments.persistence;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentRepository extends JpaRepository<PaymentEntity, UUID> {

    @Query("""
            select p from PaymentEntity p
            where p.ownerId = :owner
              and (:status is null or p.status = :status)
            order by p.createdAt desc, p.id desc
            """)
    List<PaymentEntity> firstPage(@Param("owner") UUID owner, @Param("status") PaymentEntity.Status status,
                                  Pageable page);

    @Query("""
            select p from PaymentEntity p
            where p.ownerId = :owner
              and (:status is null or p.status = :status)
              and (p.createdAt < :ts or (p.createdAt = :ts and p.id < :id))
            order by p.createdAt desc, p.id desc
            """)
    List<PaymentEntity> after(@Param("owner") UUID owner, @Param("status") PaymentEntity.Status status,
                              @Param("ts") OffsetDateTime ts, @Param("id") UUID id, Pageable page);
}
