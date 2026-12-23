package com.hy.estate.batch.geocode;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Types;
import java.util.Optional;

@Component
public class JdbcGeocodeCache implements GeocodeCache{

    private final JdbcTemplate jdbcTemplate;
    private final NamedParameterJdbcTemplate namedParameterJdbcTemplate;

    public JdbcGeocodeCache(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
        this.namedParameterJdbcTemplate = new NamedParameterJdbcTemplate(jdbcTemplate);
    }

    private static final String FIND_BY_ADDRESS_KEY = """
            SELECT status,
                ST_X(location::geometry) AS lng,
                ST_Y(location::geometry) AS lat
                FROM geocode_cache
                WHERE address_key = ?
            """;

    private static final String SAVE = """
            INSERT INTO geocode_cache (address_key, location, provider, status)
            VALUES (:addressKey,
                    ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography,
                    'KAKAO',
                    :status)
            ON CONFLICT (address_key) DO UPDATE SET
            location = EXCLUDED.location,
            status = EXCLUDED.status,
            attempt_count = geocode_cache.attempt_count + 1,
            updated_at = now()
            """;


    @Override
    public Optional<GeocodeResult> find(String addressKey) {
        return jdbcTemplate.query(FIND_BY_ADDRESS_KEY,
                (rs, rowNum) -> new GeocodeResult(
                        GeocodeStatus.valueOf(rs.getString("status")),
                        rs.getObject("lng", Double.class),
                        rs.getObject("lat", Double.class)),
                        addressKey)
                .stream()
                .findFirst();
    }

    @Override
    public void save(String addressKey, GeocodeResult result) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("addressKey", addressKey)
                .addValue("lng", result.lng(), Types.DOUBLE)
                .addValue("lat", result.lat(), Types.DOUBLE)
                .addValue("status", result.status().name());
        namedParameterJdbcTemplate.update(SAVE, params);
    }
}
