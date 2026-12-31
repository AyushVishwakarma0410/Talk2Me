package com.example.demo.Controller;

import com.example.demo.Dto.AuthDtos.LoginRequest;
import com.example.demo.Dto.AuthDtos.RegisterRequest;
import com.example.demo.Dto.AuthDtos.UserResponse;
import com.example.demo.Exception.ApiError;
import com.example.demo.Model.RefreshToken;
import com.example.demo.Model.User;
import com.example.demo.Repository.RefreshTokenRepository;
import com.example.demo.Repository.UserRepository;
import com.example.demo.Security.JwtService;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthController(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService
    ) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    public record RefreshRequest(String refreshToken) {}

    public record AuthResponse(
            String accessToken,
            String refreshToken,
            String tokenType,
            UserResponse user
    ) {}

    @PostMapping("/register")
    @Transactional
    public ResponseEntity<?> register(@RequestBody RegisterRequest request, HttpServletRequest req) {
        if (request == null || isBlank(request.username()) || isBlank(request.email()) || isBlank(request.password())) {
            return ResponseEntity.badRequest().body(ApiError.of(
                    HttpStatus.BAD_REQUEST.value(),
                    "VALIDATION_ERROR",
                    "username, email, and password are required",
                    req.getRequestURI()
            ));
        }

        String username = request.username().trim().toLowerCase();
        String email = request.email().trim().toLowerCase();

        if (userRepository.existsByUsername(username)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiError.of(
                    HttpStatus.CONFLICT.value(),
                    "CONFLICT",
                    "username already exists",
                    req.getRequestURI()
            ));
        }
        if (userRepository.existsByEmail(email)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiError.of(
                    HttpStatus.CONFLICT.value(),
                    "CONFLICT",
                    "email already exists",
                    req.getRequestURI()
            ));
        }

        User user = new User(username, email, passwordEncoder.encode(request.password()));
        User saved = userRepository.save(user);

        return ResponseEntity.status(HttpStatus.CREATED).body(issueTokens(saved));
    }

    @PostMapping("/login")
    @Transactional
    public ResponseEntity<?> login(@RequestBody LoginRequest request, HttpServletRequest req) {
        if (request == null || isBlank(request.username()) || isBlank(request.password())) {
            return ResponseEntity.badRequest().body(ApiError.of(
                    HttpStatus.BAD_REQUEST.value(),
                    "VALIDATION_ERROR",
                    "username and password are required",
                    req.getRequestURI()
            ));
        }

        String username = request.username().trim().toLowerCase();
        var userOpt = userRepository.findByUsername(username);
        if (userOpt.isEmpty() || !verifyAndUpgradePassword(userOpt.get(), request.password())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiError.of(
                    HttpStatus.UNAUTHORIZED.value(),
                    "UNAUTHORIZED",
                    "invalid credentials",
                    req.getRequestURI()
            ));
        }

        return ResponseEntity.ok(issueTokens(userOpt.get()));
    }

    @PostMapping("/refresh")
    @Transactional
    public ResponseEntity<?> refresh(@RequestBody RefreshRequest request, HttpServletRequest req) {
        if (request == null || isBlank(request.refreshToken())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiError.of(
                    HttpStatus.UNAUTHORIZED.value(),
                    "UNAUTHORIZED",
                    "refreshToken is required",
                    req.getRequestURI()
            ));
        }

        String rawRefresh = request.refreshToken().trim();
        String username;
        try {
            username = jwtService.extractUsernameIfValidRefreshToken(rawRefresh);
        } catch (JwtException ex) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiError.of(
                    HttpStatus.UNAUTHORIZED.value(),
                    "UNAUTHORIZED",
                    "Invalid or expired refresh token",
                    req.getRequestURI()
            ));
        }

        String hash = sha256Hex(rawRefresh);
        var storedOpt = refreshTokenRepository.findByTokenHash(hash);
        if (storedOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiError.of(
                    HttpStatus.UNAUTHORIZED.value(),
                    "UNAUTHORIZED",
                    "Refresh token not recognized",
                    req.getRequestURI()
            ));
        }

        RefreshToken stored = storedOpt.get();
        if (stored.isRevoked()) {
            // Reuse detected: revoke all tokens for this user
            refreshTokenRepository.deleteByUser(stored.getUser());
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiError.of(
                    HttpStatus.UNAUTHORIZED.value(),
                    "UNAUTHORIZED",
                    "Refresh token has been revoked",
                    req.getRequestURI()
            ));
        }

        stored.setRevoked(true);
        refreshTokenRepository.save(stored);

        User user = userRepository.findByUsername(username).orElse(stored.getUser());
        return ResponseEntity.ok(issueTokens(user));
    }

    @PostMapping("/logout")
    @Transactional
    public ResponseEntity<?> logout(@RequestBody(required = false) RefreshRequest request) {
        if (request != null && !isBlank(request.refreshToken())) {
            refreshTokenRepository.findByTokenHash(sha256Hex(request.refreshToken().trim()))
                    .ifPresent(token -> {
                        token.setRevoked(true);
                        refreshTokenRepository.save(token);
                    });
        }
        return ResponseEntity.noContent().build();
    }

    private AuthResponse issueTokens(User user) {
        String accessToken = jwtService.generateAccessToken(user.getUsername());
        String refreshToken = jwtService.generateRefreshToken(user.getUsername());

        RefreshToken entity = new RefreshToken();
        entity.setUser(user);
        entity.setTokenHash(sha256Hex(refreshToken));
        entity.setExpiresAt(jwtService.extractExpiration(refreshToken));
        entity.setRevoked(false);
        refreshTokenRepository.save(entity);

        return new AuthResponse(accessToken, refreshToken, "Bearer", toResponse(user));
    }

    private boolean verifyAndUpgradePassword(User user, String rawPassword) {
        String storedHash = user.getPasswordHash();
        if (storedHash == null) return false;

        if (storedHash.startsWith("dev-sha256:")) {
            if (!storedHash.equals(hashDevPassword(rawPassword))) {
                return false;
            }
            user.setPasswordHash(passwordEncoder.encode(rawPassword));
            userRepository.save(user);
            return true;
        }
        return passwordEncoder.matches(rawPassword, storedHash);
    }

    private UserResponse toResponse(User user) {
        return new UserResponse(user.getId(), user.getUsername(), user.getEmail(), user.getRole());
    }

    private String hashDevPassword(String raw) {
        return "dev-sha256:" + sha256Hex("talk2me-dev:" + raw);
    }

    private String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}