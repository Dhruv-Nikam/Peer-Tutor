package com.example.peer_tutoring_exchange.dto;

import com.example.peer_tutoring_exchange.domain.RequestStatus;
import com.example.peer_tutoring_exchange.domain.SessionRequest;
import com.example.peer_tutoring_exchange.domain.SlotStatus;
import com.example.peer_tutoring_exchange.domain.TimeSlot;

import java.time.Instant;

public record SessionRequestResponseDto(
        Long id,
        Long slotId,
        Instant slotStartTime,
        Instant slotEndTime,
        SlotStatus slotStatus,
        Long learnerId,
        String learnerEmail,
        Long tutorAccountId,
        String tutorEmail,
        String topic,
        RequestStatus status,
        Instant createdAt,
        Instant decidedAt
) {
    public static SessionRequestResponseDto from(SessionRequest request) {
        TimeSlot slot = request.getSlot();
        return new SessionRequestResponseDto(
                request.getId(),
                slot.getId(),
                slot.getStartTime(),
                slot.getEndTime(),
                slot.getStatus(),
                request.getLearner().getId(),
                request.getLearner().getEmail(),
                slot.getTutor().getAccount().getId(),
                slot.getTutor().getAccount().getEmail(),
                request.getTopic(),
                request.getStatus(),
                request.getCreatedAt(),
                request.getDecidedAt()
        );
    }
}
