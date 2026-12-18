package com.example.peer_tutoring_exchange.controller;

import com.example.peer_tutoring_exchange.domain.RequestStatus;
import com.example.peer_tutoring_exchange.dto.CreateSessionRequestDto;
import com.example.peer_tutoring_exchange.dto.SessionRequestResponseDto;
import com.example.peer_tutoring_exchange.security.AccountPrincipal;
import com.example.peer_tutoring_exchange.service.SessionRequestService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/session-requests")
@RequiredArgsConstructor
public class SessionRequestController {

    private final SessionRequestService sessionRequestService;

    @PostMapping
    @PreAuthorize("hasRole('LEARNER')")
    public ResponseEntity<SessionRequestResponseDto> createRequest(
            @AuthenticationPrincipal AccountPrincipal principal,
            @Valid @RequestBody CreateSessionRequestDto dto) {
        SessionRequestResponseDto created = sessionRequestService.createRequest(principal.getId(), dto);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/me")
    @PreAuthorize("hasAnyRole('LEARNER', 'TUTOR')")
    public ResponseEntity<List<SessionRequestResponseDto>> getMyHistory(
            @AuthenticationPrincipal AccountPrincipal principal,
            @RequestParam(required = false) RequestStatus status) {
        return ResponseEntity.ok(
                sessionRequestService.getMyHistory(principal.getId(), principal.getRole(), status)
        );
    }

    @PostMapping("/{id}/accept")
    @PreAuthorize("hasRole('TUTOR')")
    public ResponseEntity<SessionRequestResponseDto> acceptRequest(
            @PathVariable Long id,
            @AuthenticationPrincipal AccountPrincipal principal) {
        return ResponseEntity.ok(sessionRequestService.acceptRequest(id, principal.getId()));
    }

    @PostMapping("/{id}/decline")
    @PreAuthorize("hasRole('TUTOR')")
    public ResponseEntity<SessionRequestResponseDto> declineRequest(
            @PathVariable Long id,
            @AuthenticationPrincipal AccountPrincipal principal) {
        return ResponseEntity.ok(sessionRequestService.declineRequest(id, principal.getId()));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('LEARNER', 'TUTOR')")
    public ResponseEntity<SessionRequestResponseDto> cancelRequest(
            @PathVariable Long id,
            @AuthenticationPrincipal AccountPrincipal principal) {
        return ResponseEntity.ok(sessionRequestService.cancelRequest(id, principal.getId()));
    }

    @PostMapping("/{id}/complete")
    @PreAuthorize("hasRole('TUTOR')")
    public ResponseEntity<SessionRequestResponseDto> completeRequest(
            @PathVariable Long id,
            @AuthenticationPrincipal AccountPrincipal principal) {
        return ResponseEntity.ok(sessionRequestService.completeRequest(id, principal.getId()));
    }
}
