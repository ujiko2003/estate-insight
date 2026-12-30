package com.hy.estate.batch.job;

import com.hy.estate.batch.geocode.*;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.batch.infrastructure.item.ItemProcessor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class GeocodeProcessor implements ItemProcessor<GeocodeTarget, GeocodedComplex> {

    private final GeocodeService geocodeService;

    @Override
    public @Nullable GeocodedComplex process(GeocodeTarget target) throws Exception {
        String prefix = target.sidoName() + " " + target.sggName() + " ";

        GeocodeResult result = null;
        if (target.jibunAddress() != null) {
            result = geocodeService.geocode(prefix + target.jibunAddress());
        }

        boolean tryRoad = result == null || result. status() == GeocodeStatus.NOT_FOUND;
        if (tryRoad && target.roadAddress() != null) {
            result = geocodeService.geocode(prefix + target.roadAddress());
        }

        if (result == null || result.status() != GeocodeStatus.SUCCESS) {
            return null;
        }
        return new GeocodedComplex(target.aptSeq(), result.lat(), result.lng());
    }
}
