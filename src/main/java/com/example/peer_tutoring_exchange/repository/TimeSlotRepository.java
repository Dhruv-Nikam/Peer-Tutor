package com.example.peer_tutoring_exchange.repository;

import com.example.peer_tutoring_exchange.domain.TimeSlot;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface TimeSlotRepository extends JpaRepository<TimeSlot, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT ts FROM TimeSlot ts JOIN FETCH ts.tutor t JOIN FETCH t.account WHERE ts.id = :id")
    Optional<TimeSlot> findByIdForUpdate(@Param("id") Long id);

    @Query("""
            SELECT COUNT(ts) > 0 FROM TimeSlot ts
            WHERE ts.tutor.id = :tutorId
              AND ts.startTime < :endTime
              AND ts.endTime > :startTime
            """)
    boolean existsOverlappingSlot(
            @Param("tutorId") Long tutorId,
            @Param("startTime") Instant startTime,
            @Param("endTime") Instant endTime
    );
}
