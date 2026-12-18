package com.example.peer_tutoring_exchange.service;

import com.example.peer_tutoring_exchange.domain.Account;
import com.example.peer_tutoring_exchange.domain.Notification;
import com.example.peer_tutoring_exchange.domain.RequestStatus;
import com.example.peer_tutoring_exchange.domain.Role;
import com.example.peer_tutoring_exchange.domain.SessionRequest;
import com.example.peer_tutoring_exchange.domain.SlotStatus;
import com.example.peer_tutoring_exchange.domain.TimeSlot;
import com.example.peer_tutoring_exchange.dto.CreateSessionRequestDto;
import com.example.peer_tutoring_exchange.dto.SessionRequestResponseDto;
import com.example.peer_tutoring_exchange.exception.BadRequestException;
import com.example.peer_tutoring_exchange.exception.ConflictException;
import com.example.peer_tutoring_exchange.exception.ForbiddenOperationException;
import com.example.peer_tutoring_exchange.exception.ResourceNotFoundException;
import com.example.peer_tutoring_exchange.repository.AccountRepository;
import com.example.peer_tutoring_exchange.repository.NotificationRepository;
import com.example.peer_tutoring_exchange.repository.SessionRequestRepository;
import com.example.peer_tutoring_exchange.repository.TimeSlotRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SessionRequestService {

    private final SessionRequestRepository sessionRequestRepository;
    private final TimeSlotRepository timeSlotRepository;
    private final AccountRepository accountRepository;
    private final NotificationRepository notificationRepository;
    private final EntityManager entityManager;
    private final Clock clock;

    @Transactional
    public SessionRequestResponseDto createRequest(Long learnerId, CreateSessionRequestDto dto) {
        Account learner = accountRepository.findById(learnerId)
                .orElseThrow(() -> new ResourceNotFoundException("Learner account not found"));

        if (learner.getRole() != Role.LEARNER) {
            throw new ForbiddenOperationException("Only learners can create session requests");
        }

        TimeSlot slot = timeSlotRepository.findById(dto.slotId())
                .orElseThrow(() -> new ResourceNotFoundException("TimeSlot not found: " + dto.slotId()));

        Instant now = Instant.now(clock);
        if (!slot.getStartTime().isAfter(now)) {
            throw new BadRequestException("Cannot request a time slot that is in the past or already started");
        }

        if (slot.getStatus() != SlotStatus.OPEN) {
            throw new ConflictException("Slot is already booked");
        }

        boolean alreadyActive = sessionRequestRepository.existsByLearnerIdAndSlotIdAndStatusIn(
                learnerId,
                slot.getId(),
                List.of(RequestStatus.PENDING, RequestStatus.CONFIRMED)
        );
        if (alreadyActive) {
            throw new ConflictException("You already have an active request for this slot");
        }

        SessionRequest saved = sessionRequestRepository.save(SessionRequest.builder()
                .learner(learner)
                .slot(slot)
                .topic(dto.topic().trim())
                .status(RequestStatus.PENDING)
                .createdAt(now)
                .build());

        return SessionRequestResponseDto.from(
                sessionRequestRepository.findByIdWithDetails(saved.getId()).orElse(saved)
        );
    }

    @Transactional(readOnly = true)
    public List<SessionRequestResponseDto> getMyHistory(Long accountId, Role role, RequestStatus status) {
        List<SessionRequest> results = switch (role) {
            case LEARNER -> sessionRequestRepository.findHistoryForLearner(accountId, status);
            case TUTOR -> sessionRequestRepository.findHistoryForTutor(accountId, status);
        };
        return results.stream()
                .map(SessionRequestResponseDto::from)
                .toList();
    }

    @Transactional
    public SessionRequestResponseDto acceptRequest(Long requestId, Long tutorAccountId) {
        SessionRequest initial = loadRequestWithDetails(requestId);
        verifyTutorOwnership(initial, tutorAccountId);

        Long slotId = initial.getSlot().getId();
        Long learnerId = initial.getLearner().getId();

        // Clear L1 cache before acquiring pessimistic locks so entities reflect committed DB state.
        entityManager.clear();

        // Consistent lock ordering: TimeSlot first, then learner Account, preventing deadlocks.
        TimeSlot lockedSlot = timeSlotRepository.findByIdForUpdate(slotId)
                .orElseThrow(() -> new ResourceNotFoundException("TimeSlot not found"));
        Account lockedLearner = accountRepository.findByIdForUpdate(learnerId)
                .orElseThrow(() -> new ResourceNotFoundException("Learner account not found"));

        SessionRequest request = loadRequestWithDetails(requestId);

        if (request.getStatus() != RequestStatus.PENDING) {
            throw new ConflictException(
                    "Cannot accept request in status " + request.getStatus() + "; must be PENDING");
        }

        Instant now = Instant.now(clock);
        if (!lockedSlot.getStartTime().isAfter(now)) {
            throw new ConflictException("Cannot accept a request for a slot that has already started");
        }

        boolean slotHasConfirmed = sessionRequestRepository.existsBySlotIdAndStatus(
                lockedSlot.getId(), RequestStatus.CONFIRMED);
        if (lockedSlot.getStatus() != SlotStatus.OPEN || slotHasConfirmed) {
            throw new ConflictException("Slot is already booked");
        }

        boolean learnerHasOverlap = sessionRequestRepository.existsOverlappingConfirmedForLearner(
                lockedLearner.getId(),
                request.getId(),
                lockedSlot.getStartTime(),
                lockedSlot.getEndTime()
        );
        if (learnerHasOverlap) {
            throw new ConflictException("Learner already has a confirmed session overlapping this time slot");
        }

        lockedSlot.setStatus(SlotStatus.BOOKED);
        request.setStatus(RequestStatus.CONFIRMED);
        request.setConfirmedSlotId(lockedSlot.getId());
        request.setDecidedAt(now);

        timeSlotRepository.saveAndFlush(lockedSlot);
        SessionRequest saved = sessionRequestRepository.saveAndFlush(request);

        notificationRepository.save(Notification.builder()
                .recipient(lockedLearner)
                .message("Your session request #" + saved.getId()
                        + " for '" + saved.getTopic() + "' has been CONFIRMED.")
                .createdAt(now)
                .build());

        return SessionRequestResponseDto.from(saved);
    }

    @Transactional
    public SessionRequestResponseDto declineRequest(Long requestId, Long tutorAccountId) {
        SessionRequest request = loadRequestWithDetails(requestId);
        verifyTutorOwnership(request, tutorAccountId);

        if (request.getStatus() != RequestStatus.PENDING) {
            throw new ConflictException(
                    "Cannot decline request in status " + request.getStatus() + "; must be PENDING");
        }

        Instant now = Instant.now(clock);
        request.setStatus(RequestStatus.DECLINED);
        request.setConfirmedSlotId(null);
        request.setDecidedAt(now);

        SessionRequest saved = sessionRequestRepository.save(request);

        notificationRepository.save(Notification.builder()
                .recipient(request.getLearner())
                .message("Your session request #" + saved.getId()
                        + " for '" + saved.getTopic() + "' has been DECLINED.")
                .createdAt(now)
                .build());

        return SessionRequestResponseDto.from(saved);
    }

    @Transactional
    public SessionRequestResponseDto cancelRequest(Long requestId, Long actorAccountId) {
        SessionRequest initial = loadRequestWithDetails(requestId);

        boolean isLearner = initial.getLearner().getId().equals(actorAccountId);
        boolean isTutor = initial.getSlot().getTutor().getAccount().getId().equals(actorAccountId);
        if (!isLearner && !isTutor) {
            throw new ForbiddenOperationException("You are not a participant in this session request");
        }

        Long slotId = initial.getSlot().getId();
        entityManager.clear();

        TimeSlot lockedSlot = timeSlotRepository.findByIdForUpdate(slotId)
                .orElseThrow(() -> new ResourceNotFoundException("TimeSlot not found"));
        SessionRequest request = loadRequestWithDetails(requestId);

        RequestStatus currentStatus = request.getStatus();
        if (currentStatus == RequestStatus.PENDING) {
            if (!isLearner) {
                throw new ForbiddenOperationException(
                        "Only the learner can cancel a PENDING request; tutors must decline instead");
            }
        } else if (currentStatus != RequestStatus.CONFIRMED) {
            throw new ConflictException(
                    "Cannot cancel request in status " + currentStatus);
        }

        Instant now = Instant.now(clock);
        if (!lockedSlot.getStartTime().isAfter(now)) {
            throw new ConflictException("Cannot cancel a session that has already started");
        }

        if (currentStatus == RequestStatus.CONFIRMED) {
            lockedSlot.setStatus(SlotStatus.OPEN);
            request.setConfirmedSlotId(null);
            timeSlotRepository.saveAndFlush(lockedSlot);
        }

        request.setStatus(RequestStatus.CANCELLED);
        if (request.getDecidedAt() == null) {
            request.setDecidedAt(now);
        }

        SessionRequest saved = sessionRequestRepository.save(request);
        return SessionRequestResponseDto.from(saved);
    }

    @Transactional
    public SessionRequestResponseDto completeRequest(Long requestId, Long tutorAccountId) {
        SessionRequest request = loadRequestWithDetails(requestId);
        verifyTutorOwnership(request, tutorAccountId);

        if (request.getStatus() != RequestStatus.CONFIRMED) {
            throw new ConflictException(
                    "Cannot complete request in status " + request.getStatus() + "; must be CONFIRMED");
        }

        Instant now = Instant.now(clock);
        if (!now.isAfter(request.getSlot().getEndTime())) {
            throw new ConflictException("Cannot complete session before its end time");
        }

        request.setStatus(RequestStatus.COMPLETED);
        SessionRequest saved = sessionRequestRepository.save(request);
        return SessionRequestResponseDto.from(saved);
    }

    private SessionRequest loadRequestWithDetails(Long requestId) {
        return sessionRequestRepository.findByIdWithDetails(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("SessionRequest not found: " + requestId));
    }

    private void verifyTutorOwnership(SessionRequest request, Long tutorAccountId) {
        Long owningTutorAccountId = request.getSlot().getTutor().getAccount().getId();
        if (!owningTutorAccountId.equals(tutorAccountId)) {
            throw new ForbiddenOperationException("Only the tutor who owns this slot can perform this action");
        }
    }
}
