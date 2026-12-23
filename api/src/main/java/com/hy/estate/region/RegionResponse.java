package com.hy.estate.region;

/**
 * /api/regions 응답 한 건. 엔티티 → 응답 변환은 from()에 모아 둔다.
 */
public record RegionResponse(
        String sggCode,
        String sidoName,
        String sggName,
        Boolean isActive) {
    public static RegionResponse from(Region region) {
        return new RegionResponse(
                region.getSggCode(),
                region.getSidoName(),
                region.getSggName(),
                region.getIsActive());
    }
}
