package com.hy.estate.batch.geocode;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Types;
import java.util.Optional;

/**
 * GeocodeCache의 DB 구현. geocode_cache 테이블(Flyway V1)을 읽고 쓴다.
 *
 *   geocode_cache
 *     address_key   PK, 정리된 전체 주소        "서울특별시 강남구 대치동 316"
 *     location      GEOGRAPHY(POINT, 4326)      SUCCESS일 때만 값, 나머지는 NULL
 *     provider      'KAKAO'                     (나중에 브이월드를 함께 쓰면 'VWORLD', 결정 34 (C))
 *     status        SUCCESS / NOT_FOUND / FAILED
 *     attempt_count 이 주소로 저장한 횟수. FAILED가 반복되면 늘어난다
 *     updated_at    마지막 저장 시각
 *
 * - 스프링이 GeocodeService를 만들 때 GeocodeCache 타입의 빈으로 이 클래스를 찾아 넣어 준다(@Component).
 *   이 클래스가 없으면 "required a bean of type GeocodeCache" 에러로 앱이 뜨지 않는다.
 * - 1-6처럼 JPA 대신 JDBC를 쓴다(결정 55): 배치 쓰기를 JDBC로 통일, PostGIS 함수를 SQL에서 바로 쓰기 위해.
 * - 단위 테스트는 없다. 2026-12-23 롤백 트랜잭션에서 SQL을 실행해 확인했고, geocodeStep bootRun 후 테이블 조회로 확인한다.
 */
@Component
public class JdbcGeocodeCache implements GeocodeCache{

    private final JdbcTemplate jdbcTemplate;
    private final NamedParameterJdbcTemplate namedParameterJdbcTemplate;

    /**
     * - JdbcTemplate: ? 위치 파라미터용. find()에서 쓴다.
     * - NamedParameterJdbcTemplate: :이름 파라미터용. 같은 JdbcTemplate을 감싸서 만든다. save()에서 쓴다.
     * 생성자를 직접 썼기 때문에 @RequiredArgsConstructor는 필요 없다.
     */
    public JdbcGeocodeCache(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
        this.namedParameterJdbcTemplate = new NamedParameterJdbcTemplate(jdbcTemplate);
    }

    /**
     * 캐시 조회. ? = addressKey
     * - ST_X / ST_Y: 점에서 경도(X) / 위도(Y)를 꺼내는 PostGIS 함수.
     * - location::geometry: ST_X·ST_Y는 GEOMETRY 타입을 받는다. 컬럼이 GEOGRAPHY라서 형변환한다.
     *   (GEOGRAPHY = 지구 곡면 기준, 미터 단위 거리 계산용 / GEOMETRY = 평면 좌표. 1-8 반경 검색에서 차이가 중요해진다)
     * - location이 NULL이면(NOT_FOUND·FAILED) lng·lat도 NULL로 나온다.
     */
    private static final String FIND_BY_ADDRESS_KEY = """
            SELECT status,
                ST_X(location::geometry) AS lng,
                ST_Y(location::geometry) AS lat
                FROM geocode_cache
                WHERE address_key = ?
            """;

    /**
     * 캐시 저장(upsert).
     * - ST_MakePoint(:lng, :lat): 점 만들기. 순서가 (x=경도, y=위도)다. 결정 55.
     * - ST_SetSRID(..., 4326): 이 숫자가 GPS 좌표계(WGS84, EPSG:4326)라고 표시한다. 없으면 어떤 좌표계인지 모르는 점이 된다.
     * - ::geography: 컬럼 타입(GEOGRAPHY)에 맞게 변환한다.
     * - lng·lat가 NULL이면 ST_MakePoint(NULL, NULL) = NULL → location도 NULL로 저장된다.
     * - ON CONFLICT (address_key): 같은 주소가 이미 있으면(지난번 FAILED였던 주소를 재시도한 경우) 덮어쓰고 attempt_count를 1 올린다.
     *   처음 INSERT할 때는 DEFAULT 1이다.
     * - 1-6 upsert와 달리 WHERE IS DISTINCT FROM이 없다: 이 저장은 캐시에 없거나 FAILED일 때만 불리므로 항상 갱신이 맞다.
     */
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


    /**
     * - query(SQL, RowMapper, ? 값): 결과를 List로 돌려준다. 0행이면 빈 List.
     *   queryForObject는 0행이면 예외를 던져서, "캐시에 없음"이 흔한 여기서는 맞지 않는다.
     * - (rs, rowNum) -> ...: RowMapper. 결과 한 행(rs)을 GeocodeResult로 바꾸는 방법. 행마다 한 번 불린다.
     * - rs.getObject("lng", Double.class): NULL이면 null. rs.getDouble은 NULL을 0.0으로 줘서 "좌표 없음"과 구별이 안 된다.
     * - .stream().findFirst(): List의 첫 번째를 Optional로. address_key가 PK라 최대 1행이다.
     */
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

    /**
     * - MapSqlParameterSource: :이름 → 값을 하나씩 넣는 파라미터 묶음. record가 아니라 개별 값이라 1-6의
     *   SimplePropertySqlParameterSource 대신 이걸 쓴다.
     * - Types.DOUBLE: 좌표가 null일 때 DB가 "무슨 타입의 null인지" 알 수 있게 타입을 명시한다.
     *   타입 없이 null만 넘기면 함수·컬럼에 따라 "could not determine data type of parameter" 에러가 날 수 있다.
     * - status.name(): enum → "SUCCESS" 같은 문자열.
     */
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
