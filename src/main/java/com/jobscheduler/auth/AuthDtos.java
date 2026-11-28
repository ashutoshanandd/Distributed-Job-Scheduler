package com.jobscheduler.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class AuthDtos {
    private AuthDtos() {}

    public record RegisterRequest(
            @NotBlank @Email @Size(max = 190) String email,
            @NotBlank @Size(min = 8, max = 72) String password) {}

    public record LoginRequest(
            @NotBlank String email,
            @NotBlank String password) {}

    public record GoogleLoginRequest(
            @NotBlank String idToken) {}

    public record AuthResponse(
            String token,
            String tokenType,
            String email) {}
}