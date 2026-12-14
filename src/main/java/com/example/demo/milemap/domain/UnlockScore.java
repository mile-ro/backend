package com.example.demo.milemap.domain;

import com.example.demo.sigungu.SigunguCatalog;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 랜드마크 해금 점수. 점수 = 편지를 받은 서로 다른 시·군 수 + (서로 다른 보낸 사람 10명 이상이 보낸 시·군 수).
 * 프론트의 해금 기준(1 · 3 · 5 · 10점)에 쓰이고, 지도에 보이는 편지(봉인됨 · 숨기지 않음)만 센다. 열었는지는 보지 않는다.
 * 시·군 묶음 규칙은 프론트 entities/christmas-map/unlock.ts 의 cityKey 와 같아야 한다(UnlockScoreTest 의 표가 같은 값).
 */
public final class UnlockScore {

    /** 한 시·군에서 이만큼의 서로 다른 보낸 사람이 편지를 보내면 시·군 하나를 더 받은 것으로 친다. */
    static final int BONUS_SENDERS = 10;

    // 앞 2자리가 시·도. 특별시 · 광역시는 구를 모두 합쳐 하나로 센다(12는 광주와 전남이 한 코드라 따로 처리)
    private static final Set<String> METRO = Set.of("11", "26", "27", "28", "30", "31", "36");
    private static final Pattern CITY_WITH_GU = Pattern.compile("^(.+시).+구$"); // "수원시장안구" → "수원시"

    private UnlockScore() {}

    /** 보낸 사람 하나가 낸 편지 한 통. 시·군 묶음은 출발 시군구 코드로 정한다. */
    public record Sent(Long senderId, String sigunguCode) {}

    public static int of(List<Sent> letters, SigunguCatalog sigungus) {
        Map<String, Set<Long>> sendersByCity = new HashMap<>();
        for (Sent s : letters) {
            if (s.sigunguCode() == null) continue; // 출발 지역이 없는 편지는 시·군을 셀 수 없다
            String city = cityKey(s.sigunguCode(), sigungus.find(s.sigunguCode()).name());
            sendersByCity.computeIfAbsent(city, k -> new HashSet<>()).add(s.senderId());
        }
        int bonus = (int) sendersByCity.values().stream().filter(ids -> ids.size() >= BONUS_SENDERS).count();
        return sendersByCity.size() + bonus;
    }

    /** 시 단위 키. 서울 25개 구 → 서울 1곳, 수원시 4개 구 → 수원시 1곳, 광역시 소속 군과 그 밖의 시·군은 각각 1곳. */
    static String cityKey(String code, String name) {
        String sido = code.substring(0, 2);
        if (name.endsWith("군")) return code; // 광역시 안의 군(강화군 · 기장군 · 달성군 등)은 독립된 군
        if (METRO.contains(sido)) return sido;
        if (sido.equals("12") && code.compareTo("12200") >= 0 && code.compareTo("12400") < 0) return "광주";
        Matcher m = CITY_WITH_GU.matcher(name);
        return m.matches() ? m.group(1) : code;
    }
}
