package com.hy.estate.batch.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.Objects;

/**
 * 거래 1건의 "지문"(trade_key)을 만든다. API에 거래 고유 ID가 없어서 직접 만든 자연키다.
 *
 *   재료: 단지 | 계약일 | 층 | 면적 | 금액 | 동
 *   예)  "11680-218|2026-10-27|10|76.79|319000|"  →  SHA-256  →  64자 16진수 문자열
 *
 * - 재료가 같으면 언제 실행해도 같은 키 → apt_trade.trade_key UNIQUE + ON CONFLICT로 중복 없이 upsert된다.
 * - 해제 여부·등기일은 재료에 넣지 않는다. 나중에 바뀌는 값이라, 넣으면 같은 거래가 다른 키가 되어 2행이 된다.
 * - 한계: 재료가 모두 같은 진짜 별개 거래 2건은 1건으로 합쳐진다(2026-12 데이터에서 2쌍).
 * - 해시를 쓰는 이유: 재료를 이어 붙인 문자열은 길고 길이도 들쭉날쭉하다. 고정 64자로 만들어 컬럼과 인덱스를 단순하게 유지한다.
 */
public class TradeKeyGenerator {

    /**
     * @param floor   없으면 null 허용 → 빈 문자열로 넣는다
     * @param aptDong 없으면(공백 포함) 빈 문자열로 넣는다
     * @return SHA-256 hex 64자
     *
     * - 구분자 "|": 그냥 이어 붙이면 ("1","23")과 ("12","3")이 같은 문자열 "123"이 되는 충돌이 생긴다.
     * - 면적을 여기서도 setScale(2, HALF_UP): 호출하는 쪽이 반올림을 잊어도 키가 흔들리지 않게 한 번 더 고정한다.
     * - toPlainString: BigDecimal이 1E+2 같은 지수 표기로 바뀌지 않게 한다.
     */
    public static String generate(String aptSeq, LocalDate dealDate, Integer floor,
                                  BigDecimal area, int amount, String aptDong) {

        String seq = AptTradeFieldParser.blankToNull(aptSeq);

        if ( seq== null ||
            dealDate == null ||
                area == null
        ) {
            throw new IllegalArgumentException("trade_key 필수 값이 비어있습니다 : " +
                    "aptSeq=" + aptSeq + ", dealDate=" + dealDate + ", area=" + area);
        }

        String areaText = area.setScale(2, RoundingMode.HALF_UP).toPlainString();
        String floorText = Objects.toString(floor,"");
        String dongText = Objects.toString(AptTradeFieldParser.blankToNull(aptDong), "");

        String joined = String.join("|",
                seq,
                dealDate.toString(),
                floorText,
                areaText,
                String.valueOf(amount),
                dongText
                );

        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(joined.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256을 사용할 수 없습니다.",e);
        }
    }
}
