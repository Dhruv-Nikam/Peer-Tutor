package com.example.peer_tutoring_exchange.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateSessionRequestDto(
        @NotNull(message = "slotId is required")
        Long slotId,

        @NotBlank(message = "topic is required")
        @Size(max = 500, message = "topic must be at most 500 characters")
        String topic
) {
}
