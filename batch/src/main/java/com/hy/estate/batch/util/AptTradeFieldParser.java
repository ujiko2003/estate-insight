package com.hy.estate.batch.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;

/**
 * API 필드 하나하나를 DB 타입으로 바꾸는 유틸. 공공데이터 응답의 지저분한 표기를 여기서 흡수한다.
 *   - 빈 값이 ""가 아니라 " "(공백 한 칸)으로 온다
 *   - 금액에 쉼표가 있다: "335,000"
 *   - 날짜가 세 칸(dealYear/dealMonth/dealDay)으로 나뉘거나, "26.11.23" 같은 짧은 형식으로 온다
 *   - 면적의 소수 자릿수가 제각각이다: "31.402", "59.9772"
 * 모든 메서드는 static이고, 잘못된 값이면 원래 값을 메시지에 담아 IllegalArgumentException을 던진다.
 */
public class AptTradeFieldParser {

    /**
     * "26.11.23" 형식(등기일·해제일). uu = 두 자리 연도로, 2000년대로 해석한다.
     * STRICT: "26.02.30" 같은 없는 날짜를 2월 28일로 슬쩍 고치지 않고 예외로 처리한다.
     */
    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("uu.MM.dd")
            .withResolverStyle(ResolverStyle.STRICT);

    /** null·빈 문자열·공백뿐이면 null, 아니면 앞뒤 공백을 뗀 값. 다른 parse 메서드들의 공통 첫 단계다. */
    public static String blankToNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return raw.strip();
    }

    /** "8" → 8, 비면 null. 건축년도 변환에도 재사용된다. */
    public static Integer parseFloor(String raw) {
        String floor = blankToNull(raw);
        if (floor == null) return null;

        return Integer.parseInt(floor);
    }

    /** 해제 여부. 비었으면 false, "O"면 true, 그 외 값은 API 형식이 바뀐 것으로 보고 예외를 던진다. */
    public static boolean parseCancelled(String raw) {
        if (raw == null || raw.isBlank()) {
            return false;
        } else if ("O".equals(raw.strip())) {
            return true;
        } else {
            throw new IllegalArgumentException("해제여부 값이 올바르지 않습니다 : '" + raw + "'");
        }
    }

    /**
     * 전용면적 "84.935" → 84.94 (소수 둘째 자리 HALF_UP 반올림).
     * - double이 아니라 BigDecimal을 쓰는 이유: 84.94를 정확히 표현하기 위해서다(double은 84.93999...가 될 수 있다).
     *   이 값이 tradeKey의 재료라서 미세한 오차도 다른 키를 만든다.
     * - DB 컬럼 NUMERIC(8,2)와 자릿수를 맞춘다. 원래 정밀도는 원본 파일에 남아 있다.
     */
    public static BigDecimal parseArea(String raw) {

        if (blankToNull(raw) == null) throw new IllegalArgumentException("전용면적이 올바르지 않습니다 : '" + raw + "'");

        try {
            return new BigDecimal(raw.strip()).setScale(2, RoundingMode.HALF_UP);

        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("전용면적이 올바르지 않습니다 : '" + raw + "'",e);
        }
    }

    /** ("2026", "9", "30") → 2026-09-30. 숫자가 아니거나 없는 날짜(2월 30일 등)면 예외. */
    public static LocalDate parseDealDate(String y, String m, String d) {
        String rawY = blankToNull(y);
        String rawM = blankToNull(m);
        String rawD = blankToNull(d);

        try {
            return LocalDate.of(Integer.parseInt(rawY), Integer.parseInt(rawM), Integer.parseInt(rawD));
        } catch (NumberFormatException | DateTimeException e) {
            throw new IllegalArgumentException("계약일이 올바르지 않습니다 : " + y + "/" + m + "/" + d, e);
        }
    }

    /** "26.11.23" → 2026-11-23. 비었으면 null(아직 등기 전이거나 해제되지 않은 거래). */
    public static LocalDate parseShortDate(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(raw.strip(), SHORT_DATE);

        } catch (DateTimeException e) {
            throw new IllegalArgumentException("날짜 형식이 올바르지 않습니다 : '" + raw + "'", e);
        }
    }

    /** 거래금액(만원) " 335,000" → 335000. 비었거나 0 이하면 예외(필수 값). */
    public static Integer parseDealAmount(String raw) {

        if(raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("거래금액이 비어있습니다 : '" + raw + "'");
        }

        int amount = Integer.parseInt(raw.strip().replace(",", ""));

        if (amount <= 0) {
            throw new IllegalArgumentException("거래금액이 올바르지않습니다 : '" + raw + "'");
        }
        return amount;
    }
}
