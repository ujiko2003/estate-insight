package com.hy.estate.batch.client;

import java.util.List;

public record KakaoAddressResponse(List<Document> documents) {

    public record Document(String x, String y) {
    }
}
