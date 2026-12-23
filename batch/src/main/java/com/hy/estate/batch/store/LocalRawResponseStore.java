package com.hy.estate.batch.store;

import com.hy.estate.batch.config.CollectProperties;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * RawResponseStore의 로컬 파일 구현. collect.raw-dir(기본 data/raw) 아래에 key 경로 그대로 저장한다.
 * 예) key "apt-trade/sgg=11680/deal_ym=202610/run_date=2026-12-24/page-001.xml"
 *     → batch/data/raw/apt-trade/sgg=11680/.../page-001.xml  (bootRun은 batch 폴더를 기준으로 실행된다)
 * data/raw는 .gitignore 대상이라 커밋되지 않는다.
 */
@Component
public class LocalRawResponseStore implements RawResponseStore {

    private final Path baseDir;

    public LocalRawResponseStore(CollectProperties collectProperties) {
        this.baseDir = Path.of(collectProperties.rawDir());
    }

    /**
     * - Path.resolve: 기준 폴더 + 상대 경로를 합친다.
     * - createDirectories: 중간 폴더가 없으면 모두 만든다(이미 있으면 그냥 통과).
     * - 같은 key면 덮어쓴다(같은 runDate로 재시작할 때).
     * - IOException(체크 예외)을 UncheckedIOException으로 바꿔 던진다 → 인터페이스에 throws를 붙이지 않아도 되고,
     *   Step은 실패로 처리된다.
     */
    @Override
    public void save(String key, String content) {
        Path file = baseDir.resolve(key);
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, content, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("원본 저장 실패 : "+ key,e);
        }
    }
}
