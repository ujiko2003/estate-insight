package com.hy.estate.batch.store;

/**
 * 원본 응답 저장소 인터페이스. "어디에 저장하는지"를 숨긴다.
 * - 1단계: LocalRawResponseStore (로컬 파일)
 * - 2단계: S3 구현으로 교체 예정. 이 인터페이스 덕분에 FetchRawProcessor는 고칠 필요가 없다.
 * - 테스트: 메모리에 저장하는 가짜 구현(FetchRawProcessorTest.MemoryStore)을 넣는다.
 */
public interface RawResponseStore {
    /**
     * @param key     저장 위치(상대 경로). 2단계에서는 그대로 S3 객체 키가 된다.
     * @param content 응답 원문
     */
    void save(String key, String content);
}
