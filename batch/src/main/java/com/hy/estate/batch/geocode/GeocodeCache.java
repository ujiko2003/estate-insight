package com.hy.estate.batch.geocode;

import java.util.Optional;

public interface GeocodeCache {

    Optional<GeocodeResult> find(String addressKey);

    void save(String addressKey, GeocodeResult result);


}
