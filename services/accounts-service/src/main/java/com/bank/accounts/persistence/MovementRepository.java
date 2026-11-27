package com.bank.accounts.persistence;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MovementRepository extends JpaRepository<MovementEntity, UUID> {

    @Query("select m from MovementEntity m where m.accountId = :accountId order by m.bookedAt desc, m.id desc")
    List<MovementEntity> firstPage(@Param("accountId") UUID accountId, Pageable page);

    /** Paginación por cursor (keyset): estable aunque entren movimientos nuevos mientras se pagina. */
    @Query("""
            select m from MovementEntity m
            where m.accountId = :accountId
              and (m.bookedAt < :ts or (m.bookedAt = :ts and m.id < :id))
            order by m.bookedAt desc, m.id desc
            """)
    List<MovementEntity> after(@Param("accountId") UUID accountId, @Param("ts") OffsetDateTime ts,
                               @Param("id") UUID id, Pageable page);
}
