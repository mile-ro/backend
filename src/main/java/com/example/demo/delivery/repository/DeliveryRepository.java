package com.example.demo.delivery.repository;

import com.example.demo.delivery.domain.Delivery;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeliveryRepository extends JpaRepository<Delivery, Long> {

    Optional<Delivery> findByLetterId(Long letterId);
}
