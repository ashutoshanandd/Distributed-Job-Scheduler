package com.jobscheduler.auth;

import java.io.IOException;
import java.security.GeneralSecurityException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.jobscheduler.auth.AuthDtos.AuthResponse;
import com.jobscheduler.auth.AuthDtos.GoogleLoginRequest;
import com.jobscheduler.auth.AuthDtos.LoginRequest;
import com.jobscheduler.auth.AuthDtos.RegisterRequest;
import com.jobscheduler.common.ApiException;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final JwtService jwt;

    @Value("${app.google.client-id}")
    private String googleClientId;

    public AuthResponse register(RegisterRequest req) {
        String email = req.email().trim().toLowerCase();

        if (users.existsByEmail(email)) {
            throw new ApiException(HttpStatus.CONFLICT, "Email already registered");
        }

        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(encoder.encode(req.password()));

        users.save(user);

        return new AuthResponse(jwt.generate(user), "Bearer", email);
    }

    public AuthResponse login(LoginRequest req) {
        String email = req.email().trim().toLowerCase();

        User user = users.findByEmail(email)
                .filter(u -> u.getPasswordHash() != null
                        && encoder.matches(req.password(), u.getPasswordHash()))
                .orElseThrow(() -> new ApiException(
                        HttpStatus.UNAUTHORIZED,
                        "Invalid email or password"));

        return new AuthResponse(jwt.generate(user), "Bearer", email);
    }

    public AuthResponse googleLogin(GoogleLoginRequest req) {

        GoogleIdTokenVerifier verifier = new GoogleIdTokenVerifier.Builder(
                new NetHttpTransport(),
                GsonFactory.getDefaultInstance())
                .setAudience(java.util.Collections.singletonList(googleClientId))
                .build();

        GoogleIdToken idToken;

        try {
            idToken = verifier.verify(req.idToken());
        } catch (GeneralSecurityException | IOException e) {
            e.printStackTrace();

            throw new ApiException(
                    HttpStatus.UNAUTHORIZED,
                    "Invalid Google token");
        }


        if (idToken == null) {
            System.out.println("Google ID token verification returned NULL");
        }        if (idToken == null) {
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED,
                    "Invalid Google token");
        }

        GoogleIdToken.Payload payload = idToken.getPayload();

        if (!Boolean.TRUE.equals(payload.getEmailVerified())) {
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED,
                    "Google email is not verified");
        }

        String email = payload.getEmail().trim().toLowerCase();

        User user = users.findByEmail(email)
                .orElseGet(() -> {
                    User newUser = new User();
                    newUser.setEmail(email);
                    newUser.setPasswordHash(null);
                    return users.save(newUser);
                });

        return new AuthResponse(jwt.generate(user), "Bearer", email);
    }
}