package com.hy.estate.batch.job.writer;

import com.hy.estate.batch.geocode.GeocodedComplex;
import org.springframework.batch.infrastructure.item.Chunk;
import org.springframework.batch.infrastructure.item.ItemWriter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Component;

/**
 * [흐름 Step 3 - Writer] 찾은 좌표를 apt_complex.location에 저장한다.
 *
 *   입력  Chunk(최대 10개) [GeocodedComplex("11680-218", 37.4975, 127.0654), ...]
 *   SQL   UPDATE apt_complex SET location = (경도 127.0654, 위도 37.4975 점) WHERE apt_seq = '11680-218'
 *
 * - 좌표 저장 방식은 결정 55: JDBC UPDATE + PostGIS 함수. JPA 엔티티는 1-8 조회에서 쓴다.
 * - Processor가 null을 돌려준(못 찾은) 단지는 이 Chunk에 들어오지 않는다.
 * - 이 UPDATE는 location과 updated_at만 바꾼다. collectStep의 단지 upsert도 location을 건드리지 않으므로(결정 44)
 *   다음 날 같은 단지가 다시 수집돼도 좌표가 지워지지 않는다.
 */
@Component
public class GeocodeWriter implements ItemWriter<GeocodedComplex> {

    /**
     * - ST_MakePoint(x, y): 점을 만든다. x = 경도(lng, 127.x), y = 위도(lat, 37.x) 순서다.
     *   "위도, 경도"로 말하는 습관 때문에 거꾸로 넣기 쉬운, 면접 단골 실수 포인트.
     * - ST_SetSRID(..., 4326): 이 숫자들이 GPS 좌표계(WGS84, EPSG:4326)라고 표시한다. 카카오 좌표도 WGS84다.
     * - ::geography: 컬럼 타입(GEOGRAPHY)으로 변환한다. geography는 지구를 구로 보고 거리를 미터로 계산해서
     *   1-8의 "반경 1km" 검색(ST_DWithin)을 바로 쓸 수 있다.
     * - :lng, :lat, :aptSeq: 이름 붙은 파라미터. NamedParameterJdbcTemplate이 실제 값으로 바꿔 넣는다.
     */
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

    /**
     * Chunk에 담긴 단지들을 UPDATE 한 번의 묶음(batchUpdate)으로 보낸다.
     *
     * - 단지마다 SQL을 따로 보내면 DB 왕복이 10번, batchUpdate는 묶어서 한 번에 보낸다.
     * - 단지 하나가 MapSqlParameterSource 하나가 된다: {aptSeq: "11680-218", lng: 127.0654, lat: 37.4975}
     * - 이 메서드가 끝나면 Spring Batch가 chunk 트랜잭션을 커밋한다. 예외가 나면 이 chunk 전체가 롤백된다.
     */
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
