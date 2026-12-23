package com.hy.estate;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * [api 모듈의 시작점] 계속 켜져 있는 조회 API 서버(기본 포트 8081).
 * - 기동할 때 Flyway가 core의 db/migration(V1~V5) 중 아직 적용되지 않은 것을 DB에 적용한다.
 *   batch에는 Flyway를 넣지 않아서 스키마를 바꾸는 주체를 api 하나로 둔다.
 * - batch와 직접 통신하지 않는다. batch가 DB에 쌓은 데이터를 읽기만 한다.
 */
@SpringBootApplication
public class ApiApplication {

	public static void main(String[] args) {
		SpringApplication.run(ApiApplication.class, args);
	}

}
