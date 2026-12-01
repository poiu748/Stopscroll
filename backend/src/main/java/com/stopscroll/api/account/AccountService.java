package com.stopscroll.api.account;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;

@Service
public class AccountService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final RowMapper<AccountResponse> ACCOUNT_MAPPER = (result, rowNumber) ->
            new AccountResponse(
                    result.getLong("id"),
                    result.getString("name"),
                    result.getString("email"),
                    AccountRole.valueOf(result.getString("role")),
                    result.getString("family_code"),
                    result.getString("parent_name")
            );

    private final JdbcTemplate jdbcTemplate;
    private final Pbkdf2PasswordEncoder passwordEncoder =
            new Pbkdf2PasswordEncoder("", 16, 310_000, 256);

    public AccountService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String name = requiredTrimmed(request.name(), "Le nom est obligatoire.");
        String email = requiredTrimmed(request.email(), "L’adresse e-mail est obligatoire.")
                .toLowerCase();
        if (!email.contains("@") || email.length() > 254) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Adresse e-mail invalide.");
        }
        if (request.password() == null || request.password().length() < 6) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Le mot de passe doit contenir au moins 6 caractères.");
        }
        if (request.role() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Le type de compte est obligatoire.");
        }

        Long parentId = null;
        if (request.role() == AccountRole.CHILD) {
            String code = request.parentCode() == null ? "" : request.parentCode().trim();
            if (!code.matches("\\d{6}")) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Le code du parent doit contenir 6 chiffres.");
            }
            try {
                parentId = jdbcTemplate.queryForObject(
                        "SELECT id FROM app_user WHERE family_code = ? AND role = 'PARENT'",
                        Long.class,
                        code
                );
            } catch (EmptyResultDataAccessException exception) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Code parent invalide.");
            }
        } else if (request.parentCode() != null && !request.parentCode().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Le code parent est réservé aux comptes enfant.");
        }

        String familyCode = request.role() == AccountRole.PARENT ? createUniqueFamilyCode() : null;
        jdbcTemplate.update(
                "INSERT INTO app_user (name, email, password_hash, role, family_code, parent_id) VALUES (?, ?, ?, ?, ?, ?)",
                name,
                email,
                passwordEncoder.encode(request.password()),
                request.role().name(),
                familyCode,
                parentId
        );
        long userId = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        AccountResponse account = getAccount(userId);
        return new AuthResponse(createSession(userId), account);
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        if (request.email() == null || request.password() == null) {
            throw unauthorized();
        }
        AccountResponse account;
        String passwordHash;
        try {
            account = jdbcTemplate.queryForObject(
                    """
                    SELECT u.id, u.name, u.email, u.role, u.family_code, p.name AS parent_name
                    FROM app_user u LEFT JOIN app_user p ON p.id = u.parent_id
                    WHERE u.email = ?
                    """,
                    ACCOUNT_MAPPER,
                    request.email().trim().toLowerCase()
            );
            passwordHash = jdbcTemplate.queryForObject(
                    "SELECT password_hash FROM app_user WHERE id = ?",
                    String.class,
                    account.id()
            );
        } catch (EmptyResultDataAccessException exception) {
            throw unauthorized();
        }
        if (!passwordEncoder.matches(request.password(), passwordHash)) {
            throw unauthorized();
        }
        return new AuthResponse(createSession(account.id()), account);
    }

    public AccountResponse authenticate(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            throw unauthorized();
        }
        String token = authorization.substring("Bearer ".length()).trim();
        if (token.isEmpty()) {
            throw unauthorized();
        }
        String hash = sha256(token);
        try {
            long accountId = jdbcTemplate.queryForObject(
                    "SELECT user_id FROM auth_session WHERE token_hash = ? AND expires_at > ?",
                    Long.class,
                    hash,
                    java.sql.Timestamp.from(Instant.now())
            );
            jdbcTemplate.update(
                    "UPDATE auth_session SET expires_at = ? WHERE token_hash = ?",
                    java.sql.Timestamp.from(Instant.now().plusSeconds(60L * 60L * 24L * 30L)),
                    hash
            );
            return getAccount(accountId);
        } catch (EmptyResultDataAccessException exception) {
            throw unauthorized();
        }
    }

    public AccountResponse getAccount(long userId) {
        try {
            return jdbcTemplate.queryForObject(
                    """
                    SELECT u.id, u.name, u.email, u.role, u.family_code, p.name AS parent_name
                    FROM app_user u LEFT JOIN app_user p ON p.id = u.parent_id
                    WHERE u.id = ?
                    """,
                    ACCOUNT_MAPPER,
                    userId
            );
        } catch (EmptyResultDataAccessException exception) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Compte introuvable.");
        }
    }

    public void logout(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            return;
        }
        jdbcTemplate.update(
                "DELETE FROM auth_session WHERE token_hash = ?",
                sha256(authorization.substring("Bearer ".length()).trim())
        );
    }

    private String createSession(long userId) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        jdbcTemplate.update(
                "INSERT INTO auth_session (token_hash, user_id, expires_at) VALUES (?, ?, ?)",
                sha256(token),
                userId,
                java.sql.Timestamp.from(Instant.now().plusSeconds(60L * 60L * 24L * 30L))
        );
        return token;
    }

    private String createUniqueFamilyCode() {
        for (int attempt = 0; attempt < 20; attempt++) {
            String candidate = "%06d".formatted(RANDOM.nextInt(1_000_000));
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM app_user WHERE family_code = ?",
                    Integer.class,
                    candidate
            );
            if (count != null && count == 0) {
                return candidate;
            }
        }
        throw new ApiException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Impossible de générer un code familial. Réessayez."
        );
    }

    private static String requiredTrimmed(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
        return value.trim();
    }

    private static ApiException unauthorized() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "Adresse e-mail ou mot de passe invalide.");
    }

    private static String sha256(String value) {
        try {
            return java.util.HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))
            );
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is required by the Java runtime.", exception);
        }
    }
}
