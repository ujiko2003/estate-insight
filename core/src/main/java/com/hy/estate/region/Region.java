package com.hy.estate.region;

import jakarta.persistence.*;
import lombok.Getter;

/**
 * region 테이블과 짝인 JPA 엔티티. 서울 25개 구(Flyway V3 시드)이고, 수집 대상은 is_active = true인 구(강남구)다.
 *
 * - core 모듈에 있어서 api(GET /api/regions)와 batch(PrepareTargetsTasklet) 둘 다 쓴다.
 * - 테이블은 Flyway SQL(V1, V3, V4)이 만들고, JPA는 매핑만 한다(api의 ddl-auto: validate는 둘이 맞는지 검사만 한다).
 * - @Getter(Lombok): getSggCode() 같은 getter를 자동으로 만든다. setter는 없다(조회 전용).
 * - 필드 이름 sggCode ↔ 컬럼 sgg_code: Boot의 기본 이름 규칙이 camelCase를 snake_case로 바꿔 짝짓는다.
 */
@Entity
@Getter
@Table(name = "region")
public class Region {

    @Id
    // V4에서 컬럼을 CHAR(5) → VARCHAR(5)로 바꿨다. Hibernate validate가 String 필드를 VARCHAR로 기대하기 때문이다.
    @Column(length = 5)
    private String sggCode;

    @Column(nullable = false)
    private String sidoName;

    @Column(nullable = false)
    private String sggName;

    @Column(nullable = false)
    private Boolean isActive;

    // 기본 생성자
    // JPA가 DB에서 읽은 값으로 객체를 만들 때 먼저 빈 객체를 만들어야 해서 기본 생성자가 필요하다(JPA 규칙).
    public Region() {}

}