package com.example.demo.delivery.domain;

import static com.example.demo.delivery.exception.DeliveryErrorCode.*;

import com.example.demo.delivery.exception.DeliveryException;
import com.example.demo.letter.domain.Letter;
import com.example.demo.letter.domain.LetterStatus;
import com.example.demo.user.domain.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "deliveries")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Delivery {

    private static final Pattern SIGUNGU_CODE = Pattern.compile("^\\d{5}$");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "delivery_id")
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "letter_id", nullable = false, unique = true)
    private Letter letter;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recipient_user_id", nullable = false)
    private User recipient;

    @Column(name = "arrival_sigungu_code", length = 5)
    @JdbcTypeCode(SqlTypes.CHAR)
    private String arrivalSigunguCode;

    @Column(name = "arrived_at", nullable = false)
    private Instant arrivedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    private Delivery(Letter letter, User recipient, String arrivalSigunguCode, Instant arrivedAt, Instant createdAt) {
        this.letter = letter;
        this.recipient = recipient;
        this.arrivalSigunguCode = arrivalSigunguCode;
        this.arrivedAt = arrivedAt;
        this.createdAt = createdAt;
    }

    public static Delivery create(Letter letter, User recipient, String arrivalSigunguCode,
                                  Instant arrivedAt, Instant now) {
        if (letter == null) throw new DeliveryException(LETTER_REQUIRED);
        if (recipient == null) throw new DeliveryException(RECIPIENT_REQUIRED);
        if (letter.getStatus() != LetterStatus.SEALED) throw new DeliveryException(LETTER_NOT_SEALED);
        if (isSameUser(letter.getSender(), recipient)) throw new DeliveryException(SELF_DELIVERY_NOT_ALLOWED);
        if (arrivalSigunguCode != null && !SIGUNGU_CODE.matcher(arrivalSigunguCode).matches()) {
            throw new DeliveryException(INVALID_ARRIVAL_SIGUNGU_CODE);
        }
        if (now == null) throw new DeliveryException(CREATED_AT_REQUIRED);
        if (arrivedAt == null) throw new DeliveryException(ARRIVED_AT_REQUIRED);
        if (arrivedAt.isBefore(now)) throw new DeliveryException(ARRIVED_BEFORE_CREATED);
        return new Delivery(letter, recipient, arrivalSigunguCode, arrivedAt, now);
    }

    // 저장된 사용자는 ID로, 아직 ID가 없으면(단위 테스트) 객체 참조로 비교한다.
    private static boolean isSameUser(User a, User b) {
        if (a.getId() != null && b.getId() != null) return a.getId().equals(b.getId());
        return a == b;
    }
}
