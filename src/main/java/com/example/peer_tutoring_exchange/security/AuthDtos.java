package com.example.peer_tutoring_exchange.security;

import com.example.peer_tutoring_exchange.domain.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class AuthDtos {

    private AuthDtos() {
    }

    public record RegisterRequest(
            @NotBlank(message = "email is required")
            @Email(message = "email must be valid")
            String email,

            @NotBlank(message = "password is required")
            @Size(min = 8, max = 100, message = "password must be 8-100 characters")
            String password,

            @NotNull(message = "role is required")
            Role role,

            @Size(max = 1000, message = "bio must be at most 1000 characters")
            String bio
    ) {
    }

    public record LoginRequest(
            @NotBlank(message = "email is required")
            @Email(message = "email must be valid")
            String email,

            @NotBlank(message = "password is required")
            String password
    ) {
    }

    public record AuthResponse(
            String token,
            Long accountId,
            String email,
            Role role
    ) {
    }
}
