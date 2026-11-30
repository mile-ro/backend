package com.example.demo.letterevent.domain;

import static com.example.demo.letterevent.exception.LetterEventErrorCode.*;

import com.example.demo.letter.domain.Letter;
import com.example.demo.letterevent.exception.LetterEventException;
import com.example.demo.user.domain.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "letter_events")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LetterEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "event_id")
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private LetterEventType event;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "letter_id")
    private Letter letter;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column
    private String source;

    @JdbcTypeCode(SqlTypes.JSON)
    private String props;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    private LetterEvent(User user, Letter letter, LetterEventType event, String source, String props, Instant createdAt) {
        this.user = user;
        this.letter = letter;
        this.event = event;
        this.source = source;
        this.props = props;
        this.createdAt = createdAt;
    }

    /** 편지·출처·props는 없어도 된다(편지와 무관한 이벤트도 기록). */
    public static LetterEvent create(User user, Letter letter, LetterEventType event,
                                     String source, String props, Instant now) {
        if (user == null) throw new LetterEventException(USER_REQUIRED);
        if (event == null) throw new LetterEventException(EVENT_REQUIRED);
        if (now == null) throw new LetterEventException(CREATED_AT_REQUIRED);
        return new LetterEvent(user, letter, event, source, props, now);
    }
}
