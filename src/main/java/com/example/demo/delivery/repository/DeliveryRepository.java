package com.example.demo.delivery.repository;

import com.example.demo.delivery.domain.Delivery;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeliveryRepository extends JpaRepository<Delivery, Long> {

    Optional<Delivery> findByLetterId(Long letterId);

    /** 마일맵 핀의 도착 여부를 한 번에 알아볼 때 쓴다(편지마다 따로 조회하지 않는다). */
    List<Delivery> findByLetterIdIn(Collection<Long> letterIds);
}
