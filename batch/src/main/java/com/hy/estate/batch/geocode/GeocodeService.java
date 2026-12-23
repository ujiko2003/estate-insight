package com.hy.estate.batch.geocode;

import com.hy.estate.batch.client.KakaoAddressResponse;
import com.hy.estate.batch.client.KakaoGeoCodeClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class GeocodeService {

    private final KakaoGeoCodeClient kakaoGeoCodeClient;
    private final GeocodeCache geocodeCache;

    public GeocodeResult geocode(String address) {
        String key = address.strip().replaceAll("\\s+", " ");

        Optional<GeocodeResult> cached = geocodeCache.find(key);

        if(cached.isPresent() && cached.get().status() != GeocodeStatus.FAILED ) {
            return cached.get();
        }

        GeocodeResult result;

        try {
            KakaoAddressResponse response =  kakaoGeoCodeClient.searchAddress(key);
            List<KakaoAddressResponse.Document> documents = response.documents();
            if(documents.isEmpty()) {
                result = new GeocodeResult(GeocodeStatus.NOT_FOUND, null, null);
            } else {
                if (documents.size() > 1) {
                    log.info("지오코딩 결과 {}건 : {}", documents.size(), key);
                }
                KakaoAddressResponse.Document doc = documents.get(0);
                result = new GeocodeResult(GeocodeStatus.SUCCESS, Double.parseDouble(doc.x()), Double.parseDouble(doc.y()));
            }
        } catch (Exception e) {
            log.warn("지오코딩 호출 실패 : {} ({}: {})", key, e.getClass().getSimpleName(), e.getMessage());
            result = new GeocodeResult(GeocodeStatus.FAILED, null, null);
        }

        geocodeCache.save(key, result);
        return result;
    }
}
