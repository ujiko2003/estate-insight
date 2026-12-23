package com.hy.estate.region;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * GET /api/regions → 서울 25개 구 목록 JSON. 1-3에서 만든 동작 확인용 API.
 * - @RestController: 반환값을 JSON으로 바꿔 응답 본문에 쓴다.
 * - @RequestMapping("/api/regions") + @GetMapping: 이 클래스가 처리할 GET 요청 경로.
 * - @RequiredArgsConstructor: final 필드(regionRepository)를 받는 생성자를 자동으로 만든다 → 생성자 주입.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/regions")
public class RegionController {

    private final RegionRepository regionRepository;

    /** 엔티티(Region)를 그대로 내보내지 않고 RegionResponse(record)로 바꿔 응답한다. 테이블 구조가 API 응답에 그대로 묶이지 않게 하기 위해서다. */
    @GetMapping
    public List<RegionResponse> getAllRegions() {
        return regionRepository.findAll().stream()
                .map(RegionResponse::from)
                .toList();
    }
}
