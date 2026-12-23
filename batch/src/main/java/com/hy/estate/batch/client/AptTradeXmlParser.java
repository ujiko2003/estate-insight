package com.hy.estate.batch.client;

import org.springframework.stereotype.Component;
import tools.jackson.dataformat.xml.XmlMapper;

import java.util.List;

/**
 * XML 문자열 → AptTradePage. Jackson의 XmlMapper를 쓴다.
 * 1) 변환: 태그 이름과 record 필드 이름을 짝지어 AptTradeResponse로 만든다
 * 2) 검사: resultCode가 000이 아니거나 body·totalCount가 없으면 예외 → 그 대상의 chunk가 실패한다
 * 3) 정리: items가 없으면(거래 0건인 달) null 대신 빈 List로 바꾼다
 */
@Component
public class AptTradeXmlParser {

    // XmlMapper: Jackson의 XML용 매퍼. 만드는 비용이 있고 여러 스레드에서 같이 써도 안전해서 하나만 만들어 재사용한다.
    private final XmlMapper xmlMapper = new XmlMapper();

    /** @throws IllegalStateException API가 에러를 돌려줬거나 응답 형식이 예상과 다를 때 */
    public AptTradePage parse(String xml) {
        // 1. 변환 : XML 문자열 -> AptTradeResponse
        AptTradeResponse response = xmlMapper.readValue(xml, AptTradeResponse.class);
        AptTradeResponse.Body body = response.body();
        // 2. 검사 : 정상 응답이 아니면 예외

        if (response.header() == null || !"000".equals(response.header().resultCode())){
            throw new IllegalStateException("조회에 실패하였습니다.");
        }

        if (body == null || body.totalCount() == null){
            throw new IllegalStateException("결과가 존재하지 않습니다.");
        }

        // 3. 정리 : 목록 꺼내기
        List<AptTradeResponse.Item> items;
        if (body.items() == null || body.items().item() == null){
            items = List.of();
        } else {
            items = body.items().item();
        }


        return new AptTradePage(body.totalCount(), items);
    }
}
