package com.example.demo.milemap.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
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
        MileMapRepository maps = mock(MileMapRepository.class);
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
}
