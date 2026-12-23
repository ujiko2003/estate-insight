package com.hy.estate.region;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Region 조회용 Spring Data JPA 리포지토리. 인터페이스만 선언하면 구현체는 스프링이 실행 시점에 만들어 준다.
 * - JpaRepository<Region, String>: <엔티티 타입, PK 타입>. findAll(), findById() 같은 기본 메서드를 제공한다.
 */
public interface RegionRepository extends JpaRepository<Region, String> {

    /**
     * 메서드 이름 규칙으로 쿼리가 자동 생성된다: SELECT ... FROM region WHERE is_active = true
     * 수집 대상 지역을 고를 때 쓴다(PrepareTargetsTasklet).
     */
    List<Region> findByIsActiveTrue();

}
