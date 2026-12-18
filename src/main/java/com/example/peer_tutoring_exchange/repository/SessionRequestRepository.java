package com.example.peer_tutoring_exchange.repository;

import com.example.peer_tutoring_exchange.domain.RequestStatus;
import com.example.peer_tutoring_exchange.domain.SessionRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SessionRequestRepository extends JpaRepository<SessionRequest, Long> {

    @Query("""
            SELECT sr FROM SessionRequest sr
            JOIN FETCH sr.learner l
            JOIN FETCH sr.slot s
            JOIN FETCH s.tutor tp
            JOIN FETCH tp.account ta
            WHERE sr.id = :id
            """)
    Optional<SessionRequest> findByIdWithDetails(@Param("id") Long id);

    @Query("""
            SELECT sr FROM SessionRequest sr
            JOIN FETCH sr.learner l
            JOIN FETCH sr.slot s
            JOIN FETCH s.tutor tp
            JOIN FETCH tp.account ta
            WHERE l.id = :learnerId
              AND (:status IS NULL OR sr.status = :status)
            ORDER BY sr.createdAt DESC
            """)
    List<SessionRequest> findHistoryForLearner(
            @Param("learnerId") Long learnerId,
            @Param("status") RequestStatus status
    );

    @Query("""
            SELECT sr FROM SessionRequest sr
            JOIN FETCH sr.learner l
            JOIN FETCH sr.slot s
            JOIN FETCH s.tutor tp
            JOIN FETCH tp.account ta
            WHERE ta.id = :tutorAccountId
              AND (:status IS NULL OR sr.status = :status)
            ORDER BY sr.createdAt DESC
            """)
    List<SessionRequest> findHistoryForTutor(
            @Param("tutorAccountId") Long tutorAccountId,
            @Param("status") RequestStatus status
    );

    boolean existsBySlotIdAndStatus(Long slotId, RequestStatus status);

    boolean existsByLearnerIdAndSlotIdAndStatusIn(
            Long learnerId,
            Long slotId,
            Collection<RequestStatus> statuses
    );

    @Query("""
            SELECT COUNT(sr) > 0 FROM SessionRequest sr
            JOIN sr.slot s
            WHERE sr.learner.id = :learnerId
              AND sr.status = com.example.peer_tutoring_exchange.domain.RequestStatus.CONFIRMED
              AND sr.id <> :excludeRequestId
              AND s.startTime < :endTime
              AND s.endTime > :startTime
            """)
    boolean existsOverlappingConfirmedForLearner(
            @Param("learnerId") Long learnerId,
            @Param("excludeRequestId") Long excludeRequestId,
            @Param("startTime") Instant startTime,
            @Param("endTime") Instant endTime
    );
}
