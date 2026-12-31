package com.hy.estate.batch.job.processor;

import com.hy.estate.batch.client.AptTradeApiClient;
import com.hy.estate.batch.client.AptTradePage;
import com.hy.estate.batch.client.AptTradeResponse;
import com.hy.estate.batch.client.AptTradeXmlParser;
import com.hy.estate.batch.convert.AptComplexRecord;
import com.hy.estate.batch.convert.AptTradeItemConverter;
import com.hy.estate.batch.convert.AptTradeRecord;
import com.hy.estate.batch.job.RawSaveResult;
import com.hy.estate.batch.store.RawResponseStore;
import com.hy.estate.batch.util.CollectTarget;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.infrastructure.item.ItemProcessor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * [흐름 Step 2 - Processor] 대상 1개(지역, 월)를 받아 "API 호출 → 원본 저장 → 파싱 → 변환"을 하고,
 * Writer가 DB에 넣을 재료를 RawSaveResult 상자에 담아 돌려준다.
 *
 *   입력  CollectTarget("11680", "202610")
 *   출력  RawSaveResult(sggCode, dealYm, rawKey, totalCount=180,
 *                       complexRecords=[단지 91개], tradeRecords=[거래 175건])
 *
 * - ItemProcessor<입력, 출력>: Chunk Step의 가운데 칸. process()가 item마다 한 번씩 호출된다.
 * - @StepScope: Step이 실행될 때 객체를 만든다. 생성자의 #{jobParameters['runDate']}를 읽으려면 필요하다.
 * - 이 클래스는 HTTP·파일·XML·변환을 직접 하지 않는다. 각 일을 맡은 부품(apiClient, rawStore, xmlParser,
 *   AptTradeItemConverter)을 순서대로 부르는 조율자 역할이다.
 */
@Component
@StepScope
public class FetchRawProcessor implements ItemProcessor<CollectTarget, RawSaveResult> {

    /** 한 번 호출에 받을 최대 건수(API 파라미터 numOfRows). 강남구 한 달은 보통 200건 이하라 1페이지면 끝난다. */
    private static final int PAGE_SIZE = 1000;

    // 생성자로 주입받는 부품들. final이라 한 번 정해지면 바뀌지 않는다.
    private final AptTradeApiClient apiClient;
    private final AptTradeXmlParser xmlParser;
    private final RawResponseStore rawStore;
    private final String runDate;

    /**
     * 스프링이 이 생성자를 호출하며 필요한 객체를 넣어 준다(생성자 주입).
     * - apiClient, xmlParser, rawStore: @Component로 등록된 빈.
     *   rawStore는 인터페이스 타입이라 구현체(LocalRawResponseStore)가 들어온다. 2단계에서 S3 구현으로 바꿔 끼울 자리다.
     * - runDate: @Value("#{jobParameters['runDate']}") → 실행 때 넘긴 값("2026-12-24"). 원본 저장 경로에 쓴다.
     * - 테스트(FetchRawProcessorTest)에서는 스프링 없이 new FetchRawProcessor(가짜 클라이언트, ...)로 직접 만든다.
     */
    public FetchRawProcessor(
            AptTradeApiClient apiClient,
            AptTradeXmlParser xmlParser,
            RawResponseStore rawStore,
            @Value("#{jobParameters['runDate']}") String runDate) {
        this.apiClient = apiClient;
        this.xmlParser = xmlParser;
        this.rawStore = rawStore;
        this.runDate = runDate;
    }

    /**
     * 대상 1개를 처리한다. Reader가 넘긴 CollectTarget마다 한 번 호출된다.
     *
     * 1) 원본 저장 폴더(dirKey) 결정
     *    apt-trade/sgg=11680/deal_ym=202610/run_date=2026-12-24/
     *    key=value 형태라 2단계에서 그대로 S3 경로·Athena 파티션으로 쓸 수 있다.
     * 2) 페이지 반복: 호출 → 원본 저장 → 파싱 → item마다 변환해 두 Map에 담기
     * 3) Map의 값들을 List로 바꿔 RawSaveResult로 반환
     *
     * 1~3 중 어디서든 예외가 나면(API 403·429, 네트워크 오류, 파싱 실패, 변환 실패 등) 예외를 던지지 않고
     * errorMessage를 채운 "실패 결과"를 돌려준다 → Writer가 그 달만 FAILED로 기록하고, Step은 다음 달로 계속 간다.
     * (예외를 던지면 Step 전체가 멈춰 다음 달을 수집하지 못한다. 결정 24)
     */
    @Override
    public RawSaveResult process(CollectTarget target) {
        String dirKey = "apt-trade/sgg=" + target.sggCode()
                + "/deal_ym=" + target.dealYm()
                + "/run_date=" + runDate + "/";
        // dirKey를 try 바깥에 두는 이유: catch 블록에서도 실패 결과에 넣어야 하기 때문(try 안의 변수는 catch에서 안 보인다).
        try {
            // 페이지 반복용 변수. totalPages는 첫 응답을 받기 전에는 모르니 일단 1로 시작한다.
            int pageNo = 1;
            int totalPages = 1;
            int totalCount = 0;
            // 거래: 키 = tradeKey(거래 지문). 같은 응답 안에 같은 키가 두 번 나오는 경우가 있다
            //       (해제된 원거래 + 같은 조건의 재신고). 아래 규칙으로 "해제되지 않은 쪽"을 남긴다.
            // 단지: 키 = aptSeq. 같은 단지의 거래가 여러 건이어도 단지는 하나만 남긴다(은마 12건 → 1개).
            // LinkedHashMap: HashMap과 같지만 넣은 순서를 기억한다 → 실행할 때마다 결과 순서가 같아 디버깅이 쉽다.
            Map<String, AptTradeRecord> aptTradeRecordMap = new LinkedHashMap<>(); //거래 목록
            Map<String, AptComplexRecord> aptComplexRecordMap = new LinkedHashMap<>(); //단지 목록

            while (pageNo <= totalPages) {
                // 정부 API 호출. 결과는 XML 문자열 그대로다.
                String xml = apiClient.fetchPage(target.sggCode(), target.dealYm(), pageNo, PAGE_SIZE);

                // 파싱 전에 먼저 저장한다 (결정 39). 파싱이 실패해도 원본은 남는다.
                rawStore.save(dirKey + String.format("page-%03d.xml", pageNo), xml);

                // XML 문자열 → AptTradePage(totalCount, items). resultCode가 000이 아니면 여기서 예외가 난다.
                AptTradePage page = xmlParser.parse(xml);
                for (AptTradeResponse.Item item : page.items()) {
                    // item 1개 = 응답의 <item> 1개 = 단지 정보와 거래 정보가 섞인 한 줄.
                    // toTrade: 거래 부분만 골라 숫자·날짜로 변환하고 tradeKey를 만든다.
                    AptTradeRecord trade = AptTradeItemConverter.toTrade(item);
                    AptTradeRecord existing = aptTradeRecordMap.get(trade.tradeKey());

                    // 같은 키 처리 규칙: 처음 나온 키이거나, 먼저 들어간 것이 해제된 거래일 때만 교체한다.
                    // → 해제 건과 재신고 건이 어떤 순서로 와도 유효한 거래가 남는다.
                    // 무조건 put하면 응답에서 나중에 온 해제 건이 이겨서 유효 거래가 통계에서 빠진다(2026-12 실데이터에서 10건 발견).
                    // ||는 앞이 true면 뒤를 평가하지 않는다. 그래서 existing이 null일 때 existing.cancelled()가 호출되지 않는다.
                    if (existing == null || existing.cancelled()) {
                        aptTradeRecordMap.put(trade.tradeKey(), trade);
                    }

                    // toComplex: 단지 부분만 골라낸다. 같은 aptSeq로 put하면 덮어쓰므로 자동으로 중복이 제거된다(마지막 값이 남음).
                    AptComplexRecord complex = AptTradeItemConverter.toComplex(item);
                    aptComplexRecordMap.put(complex.aptSeq(), complex);
                }

                // 올림 나눗셈: (125 + 999) / 1000 = 1, (2500 + 999) / 1000 = 3. 거래가 0건이어도 최소 1페이지.
                totalPages = Math.max(1, (page.totalCount() + PAGE_SIZE - 1) / PAGE_SIZE);          // totalCount와 PAGE_SIZE로 전체 페이지 수 계산 (최소 1)
                pageNo++;
                // totalCount는 "이 페이지 건수"가 아니라 "그 달 전체 건수"라 매 페이지 같은 값이 온다 → 더하지 않고 대입한다.
                totalCount = page.totalCount();
            }
            // Map은 "키 → 값"이고 Writer는 값(record)들만 필요하므로 values()를 List로 바꿔 담는다.
            return new RawSaveResult(target.sggCode(),
                    target.dealYm(),
                    dirKey,
                    totalCount,
                    new ArrayList<>(aptComplexRecordMap.values()),
                    new ArrayList<>(aptTradeRecordMap.values()),
                    null
            );
        } catch (Exception e) {
            // 에러 메시지 만들기
            // - "예외클래스: 메시지" 형식: getMessage()는 null일 수 있다. null이 그대로 들어가면 Writer가
            //   성공으로 판단해 DONE(saved 0)을 기록한다. 클래스 이름을 붙이면 절대 null이 되지 않는다.
            // - serviceKey 가리기: 네트워크 오류 같은 일부 예외는 메시지에 요청 URL 전체(?serviceKey=실제키&...)를 담는다.
            //   그대로 last_error에 저장하면 DB에 키가 남으므로 값을 ***로 바꾼다.
            String message = (e.getClass().getSimpleName() + ": " + e.getMessage()).replaceAll("serviceKey[^&\"\\s]+","serviceKey=***");
            return new RawSaveResult(target.sggCode(), target.dealYm(), dirKey, 0, List.of(), List.of(), message);
        }
    }


}
