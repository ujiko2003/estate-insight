package com.hy.estate.batch.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * application.yml의 collect.* 설정을 담는 record.
 *
 *   collect:
 *     target-months: 3     → targetMonths = 3       runDate 기준 최근 몇 개월을 수집할지
 *     raw-dir: data/raw    → rawDir = "data/raw"    원본 XML을 저장할 기준 폴더
 *
 * - yml의 kebab-case(target-months)가 Java의 camelCase(targetMonths)와 자동으로 짝지어진다.
 * - BatchApplication의 @ConfigurationPropertiesScan 덕분에 객체가 만들어지고,
 *   필요한 곳(PrepareTargetsTasklet, LocalRawResponseStore)에 생성자로 주입된다.
 * - @Value("${collect.target-months}")를 여기저기 흩어 쓰는 대신 한 곳에 모으고 타입(int)까지 보장한다.
 */
@ConfigurationProperties(prefix = "collect")
public record CollectProperties(int targetMonths, String rawDir) {
}