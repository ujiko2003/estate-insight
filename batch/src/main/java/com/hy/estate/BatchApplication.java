package com.hy.estate;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * [batch 모듈의 시작점] 아파트 실거래가 수집 배치. 실행하면 할 일을 하고 종료되는 프로그램이다.
 *
 * 실행: ./gradlew :batch:bootRun --args='runDate=2026-12-24'
 *
 * 전체 흐름
 *   main()
 *    → 스프링이 @Component 클래스들을 객체(빈)로 만들어 둔다
 *    → Boot가 Job(aptTradeDataJob, JobConfig 참고)을 찾아 runDate 파라미터로 자동 실행한다
 *       Step 1 prepareTargetsStep : 수집할 (지역, 월) 목록 만들기           → PrepareTargetsTasklet
 *       Step 2 collectStep        : 대상마다 API 호출 → 원본 저장 → 변환 → DB upsert
 *                                   Reader(JobConfig) → FetchRawProcessor → RawKeyWriter
 *    → Job 종료 → 종료 코드와 함께 프로그램 종료
 *
 * - @SpringBootApplication이 루트 패키지(com.hy.estate)에 있어서, core 모듈의 com.hy.estate.region
 *   (Region 엔티티, RegionRepository)까지 자동으로 스캔된다. 그래서 @EntityScan이 필요 없다.
 * - @ConfigurationPropertiesScan: @ConfigurationProperties가 붙은 record(CollectProperties)를 찾아
 *   application.yml 값으로 채운 객체를 만들어 준다.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class BatchApplication {

	/**
	 * api 모듈과 달리 run() 결과를 SpringApplication.exit()과 System.exit()으로 감싼다.
	 * - SpringApplication.exit(...): 스프링을 정리하고 "종료 코드"를 계산한다. Job이 FAILED면 0이 아닌 값이 된다.
	 * - System.exit(코드): 그 코드로 프로세스를 끝낸다.
	 * 이유: 2단계에서 ECS/EventBridge가 이 종료 코드로 배치의 성공·실패를 판단한다.
	 *       감싸지 않으면 Job이 실패해도 프로세스는 0(성공)으로 끝날 수 있다.
	 */
	public static void main(String[] args) {
		System.exit(SpringApplication.exit(SpringApplication.run(BatchApplication.class, args)));
	}

}
