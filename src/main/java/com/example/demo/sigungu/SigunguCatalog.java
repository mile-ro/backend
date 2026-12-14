package com.example.demo.sigungu;

import static com.example.demo.sigungu.exception.SigunguErrorCode.UNKNOWN_SIGUNGU_CODE;

import com.example.demo.sigungu.exception.SigunguException;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 시군구 코드 → 중심 좌표 조회. 데이터는 resources/sigungu.csv (code,name,latitude,longitude). */
public class SigunguCatalog {

    private static final String RESOURCE = "/sigungu.csv";

    private final Map<String, Sigungu> byCode = new HashMap<>();

    private SigunguCatalog(List<Sigungu> sigungus) {
        sigungus.forEach(s -> byCode.put(s.code(), s));
    }

    public static SigunguCatalog of(List<Sigungu> sigungus) {
        return new SigunguCatalog(sigungus);
    }

    public static SigunguCatalog fromClasspath() {
        try (InputStream in = SigunguCatalog.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException(RESOURCE + " 를 찾을 수 없습니다.");
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            List<Sigungu> list = reader.lines().skip(1) // 헤더 제외
                    .filter(line -> !line.isBlank())
                    .map(SigunguCatalog::parse)
                    .toList();
            return new SigunguCatalog(list);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Sigungu parse(String line) {
        String[] c = line.split(",");
        return new Sigungu(c[0], c[1], Double.parseDouble(c[2]), Double.parseDouble(c[3]));
    }

    public Sigungu find(String code) {
        Sigungu sigungu = code == null ? null : byCode.get(code);
        if (sigungu == null) {
            throw new SigunguException(UNKNOWN_SIGUNGU_CODE);
        }
        return sigungu;
    }

    public boolean contains(String code) {
        return code != null && byCode.containsKey(code);
    }

    public int size() {
        return byCode.size();
    }
}
