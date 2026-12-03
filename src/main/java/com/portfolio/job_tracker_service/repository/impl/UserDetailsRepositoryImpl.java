package com.portfolio.job_tracker_service.repository.impl;

import com.portfolio.job_tracker_service.model.UserDetails;
import com.portfolio.job_tracker_service.repository.UserDetailsRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

@Repository
@Slf4j
@RequiredArgsConstructor
public class UserDetailsRepositoryImpl implements UserDetailsRepository {

    private final NamedParameterJdbcTemplate namedParameterJdbcTemplate;

    /**
     * Check if user exists by userId
     */
    @Override
    public boolean existsByUserId(String userId) {
        String sql = """
            SELECT COUNT(*)
            FROM user_details
            WHERE user_id = :userId
        """;

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("userId", userId);

        Integer count = namedParameterJdbcTemplate.queryForObject(sql, params, Integer.class);
        return count != null && count > 0;
    }

    /**
     * Find user by userId
     */
    @Override
    public Optional<UserDetails> findByUserId(UUID userId) {
        String sql = """
            SELECT id, email, first_name, last_name, roles, created_at
            FROM user_details WHERE id = :userId
        """;

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("userId", userId);

        try {
            UserDetails user = namedParameterJdbcTemplate.queryForObject(sql, params, rowMapper);
            log.info("User is found");
            return Optional.ofNullable(user);
        } catch (EmptyResultDataAccessException e) {
            return Optional.empty();
        }
    }
    @Override
    public UserDetails save(UserDetails userDetails) {
        String sql = """
            INSERT INTO user_details (id, email, first_name, last_name, roles, created_at)
            VALUES (:userId, :email, :firstName, :lastName, :roles, :createdAt)
            ON CONFLICT (id) DO NOTHING
        """;

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("userId", userDetails.id())
                .addValue("email",userDetails.email())
                .addValue("firstName", userDetails.firstName())
                .addValue("lastName", userDetails.lastName())
                .addValue("roles", userDetails.roles())
                .addValue("createdAt", LocalDateTime.now());

        // A parallel first request for the same user may have inserted the row already: then this is a no-op
        int inserted = namedParameterJdbcTemplate.update(sql, params);
        if (inserted > 0) log.info("User saved to database: id={}", userDetails.id());
        return userDetails;
    }

    @Override
    public Optional<UserDetails> findByEmail(String email) {
        String sql = """
            SELECT id, email, first_name, last_name, roles
            FROM user_details WHERE email = :email
        """;
        try {
            UserDetails user = namedParameterJdbcTemplate.queryForObject(
                    sql, new MapSqlParameterSource("email", email), rowMapper);
            return Optional.ofNullable(user);
        } catch (EmptyResultDataAccessException e) {
            return Optional.empty();
        }
    }

    @Override
    public void migrateUserId(UUID oldId, UUID newId) {
        // INSERT new row first so FK constraints are satisfied when updating child tables.
        // ON CONFLICT: the dashboard fires several requests at once, so two of them can migrate the same user.
        // Postgres makes the second INSERT wait until the first transaction commits, then skips it; the
        // UPDATEs and DELETE below then match no rows, because the first transaction already moved them.
        int inserted = namedParameterJdbcTemplate.update("""
                INSERT INTO user_details (id, first_name, last_name, email, roles, created_at)
                SELECT :newId, first_name, last_name, email, roles, created_at
                FROM user_details WHERE id = :oldId
                ON CONFLICT (id) DO NOTHING
                """,
                new MapSqlParameterSource("newId", newId).addValue("oldId", oldId));

        namedParameterJdbcTemplate.update(
                "UPDATE job_application_history SET user_id = :newId WHERE user_id = :oldId",
                new MapSqlParameterSource("newId", newId).addValue("oldId", oldId));

        namedParameterJdbcTemplate.update(
                "UPDATE job_application SET user_id = :newId WHERE user_id = :oldId",
                new MapSqlParameterSource("newId", newId).addValue("oldId", oldId));

        // user_cv also has an FK to user_details; without this the DELETE below fails for users with a CV
        namedParameterJdbcTemplate.update(
                "UPDATE user_cv SET user_id = :newId WHERE user_id = :oldId",
                new MapSqlParameterSource("newId", newId).addValue("oldId", oldId));

        namedParameterJdbcTemplate.update(
                "DELETE FROM user_details WHERE id = :oldId",
                new MapSqlParameterSource("oldId", oldId));

        if (inserted > 0) log.info("Migrated user UUID {} → {}", oldId, newId);
    }

    private final RowMapper<UserDetails> rowMapper = (rs, rowNum) -> new UserDetails(
            (UUID) rs.getObject("id"),
            rs.getString("first_name"),
            rs.getString("last_name"),
            rs.getString("email"),
            rs.getString("roles")
    );
}
