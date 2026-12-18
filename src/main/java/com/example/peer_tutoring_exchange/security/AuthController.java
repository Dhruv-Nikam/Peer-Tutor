package com.example.peer_tutoring_exchange.security;

import com.example.peer_tutoring_exchange.domain.Account;
import com.example.peer_tutoring_exchange.domain.Role;
import com.example.peer_tutoring_exchange.domain.TutorProfile;
import com.example.peer_tutoring_exchange.exception.ConflictException;
import com.example.peer_tutoring_exchange.repository.AccountRepository;
import com.example.peer_tutoring_exchange.repository.TutorProfileRepository;
import com.example.peer_tutoring_exchange.security.AuthDtos.AuthResponse;
import com.example.peer_tutoring_exchange.security.AuthDtos.LoginRequest;
import com.example.peer_tutoring_exchange.security.AuthDtos.RegisterRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AccountRepository accountRepository;
    private final TutorProfileRepository tutorProfileRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;

    @PostMapping("/register")
    @Transactional
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();
        if (accountRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException("An account with this email already exists");
        }

        Account account = accountRepository.save(Account.builder()
                .email(normalizedEmail)
                .passwordHash(passwordEncoder.encode(request.password()))
                .role(request.role())
                .build());

        if (request.role() == Role.TUTOR) {
            tutorProfileRepository.save(TutorProfile.builder()
                    .account(account)
                    .bio(request.bio() != null ? request.bio().trim() : "")
                    .build());
        }

        AccountPrincipal principal = new AccountPrincipal(account);
        String token = jwtService.generateToken(principal);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new AuthResponse(token, account.getId(), account.getEmail(), account.getRole()));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(
                        request.email().trim().toLowerCase(),
                        request.password()
                )
        );
        AccountPrincipal principal = (AccountPrincipal) authentication.getPrincipal();
        String token = jwtService.generateToken(principal);
        return ResponseEntity.ok(
                new AuthResponse(token, principal.getId(), principal.getEmail(), principal.getRole())
        );
    }
}
