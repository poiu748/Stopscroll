package com.stopscroll.api.family;

import com.stopscroll.api.account.AccountResponse;
import com.stopscroll.api.account.AccountRole;
import com.stopscroll.api.account.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.List;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.sql.Date;
import java.util.HashSet;
import java.util.Set;
import java.util.ArrayList;

@Service
public class FamilyService {
    private final JdbcTemplate jdbcTemplate;
    private final Pbkdf2PasswordEncoder passwordEncoder =
            new Pbkdf2PasswordEncoder("", 16, 310_000, 256);

    public FamilyService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<ChildResponse> getChildren(AccountResponse account) {
        requireParent(account);
        return jdbcTemplate.query(
                "SELECT id, name, email FROM app_user WHERE parent_id = ? AND role = 'CHILD' ORDER BY name",
                (result, rowNumber) -> new ChildResponse(
                        result.getLong("id"),
                        result.getString("name"),
                        result.getString("email")
                ),
                account.id()
        );
    }

    @Transactional
    public ChildResponse createChild(AccountResponse parent, CreateChildRequest request) {
        requireParent(parent);
        String name = required(request.name(), "Le nom est obligatoire.");
        String email = required(request.email(), "L’adresse e-mail est obligatoire.")
                .toLowerCase(Locale.ROOT);
        if (name.length() > 120) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Le nom est trop long.");
        }
        if (!email.contains("@") || email.length() > 254) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Adresse e-mail invalide.");
        }
        if (request.password() == null || request.password().length() < 6) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Le mot de passe doit contenir au moins 6 caractères.");
        }

        jdbcTemplate.update(
                "INSERT INTO app_user (name, email, password_hash, role, parent_id) VALUES (?, ?, ?, 'CHILD', ?)",
                name,
                email,
                passwordEncoder.encode(request.password()),
                parent.id()
        );
        long childId = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        return new ChildResponse(childId, name, email);
    }

    public List<ChildScoreResponse> getChildScores(AccountResponse parent, long childId, int days) {
        requireParent(parent);
        assertChildLinked(parent.id(), childId);
        if (days < 1 || days > 30) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "La période doit être comprise entre 1 et 30 jours.");
        }
        LocalDate firstDay = LocalDate.now().minusDays(days - 1L);
        return jdbcTemplate.query(
                "SELECT score_date, points FROM child_daily_score WHERE child_id = ? AND score_date >= ? ORDER BY score_date",
                (result, rowNumber) -> new ChildScoreResponse(
                        result.getDate("score_date").toLocalDate().toString(),
                        result.getInt("points")
                ),
                childId,
                Date.valueOf(firstDay)
        );
    }

    @Transactional
    public void saveMyScores(AccountResponse child, List<DailyScoreRequest> scores) {
        if (child.role() != AccountRole.CHILD) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Seul un compte enfant peut synchroniser ses points.");
        }
        if (scores == null || scores.size() > 30) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "La synchronisation accepte au maximum 30 journées.");
        }

        LocalDate today = LocalDate.now();
        LocalDate firstAllowedDay = today.minusDays(29);
        Set<LocalDate> scoreDates = new HashSet<>();
        for (DailyScoreRequest score : scores) {
            if (score == null || score.points() == null || score.points() < 0 || score.points() > 1) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Les points quotidiens doivent être compris entre 0 et 1.");
            }
            LocalDate scoreDate;
            try {
                scoreDate = LocalDate.parse(score.date());
            } catch (DateTimeParseException | NullPointerException exception) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "La date des points est invalide.");
            }
            if (scoreDate.isBefore(firstAllowedDay) || scoreDate.isAfter(today) || !scoreDates.add(scoreDate)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "La période des points est invalide.");
            }
            jdbcTemplate.update(
                    """
                    INSERT INTO child_daily_score (child_id, score_date, points)
                    VALUES (?, ?, ?)
                    ON DUPLICATE KEY UPDATE points = VALUES(points)
                    """,
                    child.id(),
                    Date.valueOf(scoreDate),
                    score.points()
            );
        }
    }

    public List<AppUsageResponse> getChildUsage(AccountResponse parent, long childId, String date) {
        requireParent(parent);
        assertChildLinked(parent.id(), childId);
        LocalDate usageDate = parseUsageDate(date);
        return jdbcTemplate.query(
                """
                SELECT package_name, app_name, usage_millis
                FROM child_app_daily_usage
                WHERE child_id = ? AND usage_date = ?
                ORDER BY app_name
                """,
                (result, rowNumber) -> new AppUsageResponse(
                        result.getString("package_name"),
                        result.getString("app_name"),
                        result.getLong("usage_millis")
                ),
                childId,
                Date.valueOf(usageDate)
        );
    }

    @Transactional
    public void syncMyUsage(AccountResponse child, AppUsageSyncRequest request) {
        if (child.role() != AccountRole.CHILD) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Seul un compte enfant peut synchroniser son temps d’utilisation.");
        }
        if (request == null || request.apps() == null || request.apps().size() > 500) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "La synchronisation doit contenir au maximum 500 applications.");
        }
        LocalDate usageDate = parseUsageDate(request.date());
        Set<String> packageNames = new HashSet<>();
        List<Object[]> batch = new ArrayList<>();
        for (AppUsageSyncRequest.Entry app : request.apps()) {
            if (app == null || app.usageMillis() == null ||
                    app.usageMillis() < 0 || app.usageMillis() > 86_400_000L) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Le temps d’utilisation quotidien est invalide.");
            }
            String packageName = required(app.packageName(), "Le nom du package est obligatoire.");
            String appName = required(app.appName(), "Le nom de l’application est obligatoire.");
            if (packageName.length() > 255 || appName.length() > 255) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Le nom de l’application est trop long.");
            }
            if (!packageNames.add(packageName)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Une application ne peut apparaître qu’une fois par synchronisation.");
            }
            batch.add(new Object[]{
                    child.id(),
                    Date.valueOf(usageDate),
                    packageName,
                    appName,
                    app.usageMillis()
            });
        }

        if (!batch.isEmpty()) {
            jdbcTemplate.batchUpdate(
                    """
                    INSERT INTO child_app_daily_usage
                        (child_id, usage_date, package_name, app_name, usage_millis)
                    VALUES (?, ?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE app_name = VALUES(app_name), usage_millis = VALUES(usage_millis)
                    """,
                    batch
            );
        }
    }

    public List<AppLimitResponse> getMyLimits(AccountResponse account) {
        if (account.role() != AccountRole.CHILD) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Seul un compte enfant peut consulter ses limites familiales.");
        }
        return getLimits(account.parentName() == null ? -1 : findParentId(account.id()), account.id());
    }

    public List<AppLimitResponse> getChildLimits(AccountResponse parent, long childId) {
        requireParent(parent);
        assertChildLinked(parent.id(), childId);
        return getLimits(parent.id(), childId);
    }

    @Transactional
    public AppLimitResponse saveChildLimit(AccountResponse parent, long childId, AppLimitRequest request) {
        requireParent(parent);
        assertChildLinked(parent.id(), childId);
        String packageName = required(request.packageName(), "Le nom du package est obligatoire.");
        String appName = required(request.appName(), "Le nom de l’application est obligatoire.");
        if (packageName.length() > 255 || appName.length() > 255) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Le nom de l’application est trop long.");
        }
        if (request.limitMinutes() == null || request.limitMinutes() < 1 || request.limitMinutes() > 1440) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "La limite doit être comprise entre 1 et 1440 minutes.");
        }
        boolean limited = request.limited() == null || request.limited();
        jdbcTemplate.update(
                """
                INSERT INTO app_limit (parent_id, child_id, package_name, app_name, limit_minutes, limited)
                VALUES (?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE parent_id = VALUES(parent_id), app_name = VALUES(app_name),
                    limit_minutes = VALUES(limit_minutes), limited = VALUES(limited)
                """,
                parent.id(),
                childId,
                packageName,
                appName,
                request.limitMinutes(),
                limited
        );
        return new AppLimitResponse(packageName, appName, request.limitMinutes(), limited);
    }

    @Transactional
    public void deleteChildLimit(AccountResponse parent, long childId, String packageName) {
        requireParent(parent);
        assertChildLinked(parent.id(), childId);
        jdbcTemplate.update(
                "DELETE FROM app_limit WHERE parent_id = ? AND child_id = ? AND package_name = ?",
                parent.id(),
                childId,
                packageName
        );
    }

    private List<AppLimitResponse> getLimits(long parentId, long childId) {
        return jdbcTemplate.query(
                """
                SELECT package_name, app_name, limit_minutes, limited
                FROM app_limit WHERE parent_id = ? AND child_id = ? ORDER BY app_name
                """,
                (result, rowNumber) -> new AppLimitResponse(
                        result.getString("package_name"),
                        result.getString("app_name"),
                        result.getInt("limit_minutes"),
                        result.getBoolean("limited")
                ),
                parentId,
                childId
        );
    }

    private long findParentId(long childId) {
        Long parentId = jdbcTemplate.query(
                "SELECT parent_id FROM app_user WHERE id = ?",
                result -> result.next() ? result.getLong(1) : null,
                childId
        );
        if (parentId == null) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Aucun compte parent n’est associé à cet enfant.");
        }
        return parentId;
    }

    private static LocalDate parseUsageDate(String value) {
        LocalDate usageDate;
        try {
            usageDate = LocalDate.parse(value);
        } catch (DateTimeParseException | NullPointerException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "La date d’utilisation est invalide.");
        }
        LocalDate today = LocalDate.now();
        if (usageDate.isBefore(today.minusDays(30)) || usageDate.isAfter(today.plusDays(1))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "La date d’utilisation est hors période.");
        }
        return usageDate;
    }

    private void assertChildLinked(long parentId, long childId) {
        Integer linked = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM app_user WHERE id = ? AND parent_id = ? AND role = 'CHILD'",
                Integer.class,
                childId,
                parentId
        );
        if (linked == null || linked != 1) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Cet enfant n’est pas associé à votre compte.");
        }
    }

    private static void requireParent(AccountResponse account) {
        if (account.role() != AccountRole.PARENT) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Cette action est réservée au compte parent.");
        }
    }

    private static String required(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
        return value.trim();
    }
}
