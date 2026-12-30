package com.hy.estate.batch.job;

import com.hy.estate.batch.geocode.GeocodedComplex;
import org.springframework.batch.infrastructure.item.Chunk;
import org.springframework.batch.infrastructure.item.ItemWriter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Component;

@Component
public class GeocodeWriter implements ItemWriter<GeocodedComplex> {

    private static final String UPDATE_LOCATION = """
            UPDATE apt_complex
            SET location = ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography,
            updated_at = now()
            WHERE apt_seq = :aptSeq
            """;

    private final NamedParameterJdbcTemplate namedParameterJdbcTemplate;

    public GeocodeWriter(NamedParameterJdbcTemplate namedParameterJdbcTemplate, JdbcTemplate jdbcTemplate) {
        this.namedParameterJdbcTemplate = new NamedParameterJdbcTemplate(jdbcTemplate);
    }

    @Override
    public void write(Chunk<? extends GeocodedComplex> chunk) throws Exception {
        SqlParameterSource[] params = chunk.getItems().stream()
                .map(c -> new MapSqlParameterSource()
                        .addValue("aptSeq", c.aptSeq())
                        .addValue("lng", c.lng())
                        .addValue("lat", c.lat()))
                .toArray(SqlParameterSource[]::new);
        namedParameterJdbcTemplate.batchUpdate(UPDATE_LOCATION, params);
    }
}
