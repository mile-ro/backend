package com.example.demo.milemap.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.example.demo.delivery.repository.DeliveryRepository;
import com.example.demo.letter.domain.LetterStatus;
import com.example.demo.letter.repository.LetterRepository;
import com.example.demo.letter.repository.MapStamp;
import com.example.demo.milemap.domain.MileMap;
import com.example.demo.milemap.repository.MileMapRepository;
import com.example.demo.photo.PhotoReadUrls;
import com.example.demo.sigungu.SigunguCatalog;
import com.example.demo.user.domain.User;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.ObjectMapper;

/** 마일맵 보기 캐시 동작만 확인한다(DB 없이). 응답 내용은 MileMapViewServiceDbTest. */
class MileMapViewServiceCacheTest {

    private static final UUID PUBLIC_ID = UUID.fromString("3f2a8c1e-0000-4000-8000-000000000001");
    private static final Instant T0 = Instant.parse("2026-12-05T00:00:00Z");

    private final LetterRepository letters = mock(LetterRepository.class);
    private final Clock clock = mock(Clock.class);
    private final MileMapRepository maps = mock(MileMapRepository.class);
    private MileMapViewService service;

    @BeforeEach
    void setUp() {
        MileMap map = mock(MileMap.class);
        User owner = mock(User.class);
        given(owner.getId()).willReturn(7L);
        given(map.getId()).willReturn(1L);
        given(map.getPublicId()).willReturn(PUBLIC_ID);
        given(map.getOwner()).willReturn(owner);
        given(map.getName()).willReturn("혜지");
        given(map.getOpensAt()).willReturn(T0.plusSeconds(86_400));
        given(map.getHomeSigunguCode()).willReturn("11440");
        given(maps.findByPublicId(PUBLIC_ID)).willReturn(Optional.of(map));
        given(letters.stampOf(1L, LetterStatus.SEALED)).willReturn(new MapStamp(0, null, 0));
        given(letters.findByMileMap_IdAndStatusAndHiddenAtIsNullOrderBySealedAtAscIdAsc(1L, LetterStatus.SEALED))
                .willReturn(List.of());
        given(clock.instant()).willReturn(T0);
        service = new MileMapViewService(maps, letters, mock(DeliveryRepository.class), mock(PhotoReadUrls.class),
                mock(SigunguCatalog.class), new ObjectMapper(), clock, mock(PlatformTransactionManager.class));
    }

    private void view(Long viewer) {
        service.view(PUBLIC_ID.toString(), viewer);
    }

    private int builds() {
        return org.mockito.Mockito.mockingDetails(letters).getInvocations().stream()
                .filter(i -> i.getMethod().getName().startsWith("findByMileMap_Id")).toList().size();
    }

    @Test
    void 확인값이_같으면_두_번째부터는_다시_만들지_않는다() {
        view(null);
        view(null);
        view(null);

        assertThat(builds()).isEqualTo(1);
    }

    @Test
    void 편지가_바뀌어_확인값이_달라지면_바로_다시_만든다() {
        view(null);
        given(letters.stampOf(1L, LetterStatus.SEALED)).willReturn(new MapStamp(1, T0, 0));
        view(null);

        assertThat(builds()).isEqualTo(2);
    }

    @Test
    void 열린_편지_수만_달라져도_다시_만든다() {
        view(null);
        given(letters.stampOf(1L, LetterStatus.SEALED)).willReturn(new MapStamp(0, null, 1));
        view(null);

        assertThat(builds()).isEqualTo(2);
    }

    @Test
    void 확인값이_같아도_2초가_지나면_다시_만든다() {
        view(null);
        given(clock.instant()).willReturn(T0.plusSeconds(1));
        view(null);
        assertThat(builds()).isEqualTo(1);

        given(clock.instant()).willReturn(T0.plusSeconds(2));
        view(null);
        assertThat(builds()).isEqualTo(2);
    }

    @Test
    void 주인과_친구는_따로_캐시한다() {
        view(7L);
        view(null);
        view(7L);
        view(8L); // 다른 친구는 친구끼리 같은 캐시를 쓴다

        assertThat(builds()).isEqualTo(2);
        verify(letters, times(4)).stampOf(any(), any()); // 확인은 요청마다 한다
    }

    /** 마일맵 하나를 더 만든다(번호 id, 공개 주소 publicId). 편지는 없다. */
    private void addMap(long id, UUID publicId) {
        MileMap other = mock(MileMap.class);
        User owner = mock(User.class);
        given(owner.getId()).willReturn(7L);
        given(other.getId()).willReturn(id);
        given(other.getPublicId()).willReturn(publicId);
        given(other.getOwner()).willReturn(owner);
        given(other.getName()).willReturn("다른 맵");
        given(other.getOpensAt()).willReturn(T0.plusSeconds(86_400));
        given(other.getHomeSigunguCode()).willReturn("11440");
        given(maps.findByPublicId(publicId)).willReturn(Optional.of(other));
        given(letters.stampOf(id, LetterStatus.SEALED)).willReturn(new MapStamp(0, null, 0));
        given(letters.findByMileMap_IdAndStatusAndHiddenAtIsNullOrderBySealedAtAscIdAsc(id, LetterStatus.SEALED))
                .willReturn(List.of());
    }

    /** 1번 마일맵의 편지 조회 중 첫 번째만 gate가 열릴 때까지 멈춘다. 멈춘 요청이 들어오면 entered가 줄어든다. */
    private void blockFirstBuildOfMap1(CountDownLatch entered, CountDownLatch gate) {
        AtomicInteger calls = new AtomicInteger();
        given(letters.findByMileMap_IdAndStatusAndHiddenAtIsNullOrderBySealedAtAscIdAsc(1L, LetterStatus.SEALED))
                .willAnswer(i -> {
                    if (calls.getAndIncrement() == 0) {
                        entered.countDown();
                        gate.await(10, TimeUnit.SECONDS);
                    }
                    return List.of();
                });
    }

    @Test
    void 같은_확인값으로_몰리면_만드는_중인_것을_기다려_한_번만_만든다() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch gate = new CountDownLatch(1);
        blockFirstBuildOfMap1(entered, gate);

        CompletableFuture<?> first = CompletableFuture.runAsync(() -> view(null));
        assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue(); // 첫 요청이 만드는 중
        List<CompletableFuture<?>> waiting = List.of(
                CompletableFuture.runAsync(() -> view(null)), CompletableFuture.runAsync(() -> view(null)),
                CompletableFuture.runAsync(() -> view(null)));
        Thread.sleep(200); // 나머지가 칸에 들어와 기다리는 시간
        gate.countDown();

        first.get(5, TimeUnit.SECONDS);
        for (CompletableFuture<?> f : waiting) f.get(5, TimeUnit.SECONDS);
        assertThat(builds()).isEqualTo(1);
    }

    @Test
    void 한_마일맵을_만드는_동안에도_다른_마일맵_조회는_기다리지_않는다() throws Exception {
        // 내부 해시 칸은 열여섯 개 안팎이라, 마일맵을 많이 두면 그중 일부는 멈춘 마일맵과 같은 칸에 떨어진다
        List<UUID> others = new java.util.ArrayList<>();
        for (long id = 2; id <= 65; id++) {
            UUID publicId = UUID.fromString(String.format("3f2a8c1e-0000-4000-8000-%012d", id));
            addMap(id, publicId);
            others.add(publicId);
        }
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch gate = new CountDownLatch(1);
        blockFirstBuildOfMap1(entered, gate);

        CompletableFuture<?> stuck = CompletableFuture.runAsync(() -> view(null));
        assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();

        // 1번이 멈춰 있어도 다른 마일맵은 바로 끝나야 한다(compute 안에서 만들면 같은 칸의 것은 여기서 기다린다)
        for (UUID other : others) {
            CompletableFuture.runAsync(() -> service.view(other.toString(), null)).get(2, TimeUnit.SECONDS);
        }

        gate.countDown();
        stuck.get(5, TimeUnit.SECONDS);
    }

    @Test
    void 만드는_중이면_시계가_2초를_넘겨도_같은_확인값_요청은_새로_만들지_않고_기다린다() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch gate = new CountDownLatch(1);
        blockFirstBuildOfMap1(entered, gate);

        CompletableFuture<?> first = CompletableFuture.runAsync(() -> view(null));
        assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue(); // DB가 느려 첫 생성이 아직 안 끝남

        given(clock.instant()).willReturn(T0.plusSeconds(3)); // 응답 TTL(2초)보다 오래 지났다
        CompletableFuture<?> second = CompletableFuture.runAsync(() -> view(null));
        Thread.sleep(300); // 두 번째 요청이 칸에 들어와 기다리는 시간
        assertThat(builds()).isEqualTo(1); // 생성 중인 것은 TTL로 교체하지 않는다. 지연이 길수록 중복 조회가 쌓이지 않게

        gate.countDown();
        first.get(5, TimeUnit.SECONDS);
        second.get(5, TimeUnit.SECONDS);
        assertThat(builds()).isEqualTo(1);
    }

    @Test
    void 확인값이_바뀌면_만드는_중인_옛_것을_기다리지_않고_새로_만든다() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch gate = new CountDownLatch(1);
        blockFirstBuildOfMap1(entered, gate);

        CompletableFuture<?> stuck = CompletableFuture.runAsync(() -> view(null));
        assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue(); // 옛 확인값(편지 0통)으로 만드는 중

        // 그 사이 편지가 봉인됐다. 지금 온 요청은 옛 것이 끝나길 기다리면 봉인 전 응답을 받게 된다.
        given(letters.stampOf(1L, LetterStatus.SEALED)).willReturn(new MapStamp(1, T0, 0));
        CompletableFuture.runAsync(() -> view(null)).get(2, TimeUnit.SECONDS);

        gate.countDown();
        stuck.get(5, TimeUnit.SECONDS);
    }

    @Test
    void 만들다_실패하면_남기지_않고_다음_요청이_다시_만든다() {
        given(letters.findByMileMap_IdAndStatusAndHiddenAtIsNullOrderBySealedAtAscIdAsc(1L, LetterStatus.SEALED))
                .willThrow(new IllegalStateException("DB 오류"))
                .willReturn(List.of());

        assertThatThrownBy(() -> view(null)).isInstanceOf(IllegalStateException.class).hasMessage("DB 오류");
        view(null); // 실패한 응답이 캐시에 남아 있으면 여기서도 예외가 난다

        assertThat(builds()).isEqualTo(2);
    }
}
