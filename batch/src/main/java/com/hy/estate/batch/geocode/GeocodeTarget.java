package com.hy.estate.batch.geocode;

public record GeocodeTarget(
        String aptSeq,
        String sidoName,
        String sggName,
        String jibunAddress,
        String roadAddress
        ) {
}
