package com.example.demo.archive.domain;

import static com.example.demo.archive.exception.ArchiveErrorCode.*;

import com.example.demo.archive.exception.ArchiveException;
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
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "archives", uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "letter_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Archive {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "archive_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "letter_id", nullable = false)
    private Letter letter;

    @Column(name = "archived_at", nullable = false)
    private Instant archivedAt;

    private Archive(User user, Letter letter, Instant archivedAt) {
        this.user = user;
        this.letter = letter;
        this.archivedAt = archivedAt;
    }

    public static Archive create(User user, Letter letter, Instant now) {
        if (user == null) throw new ArchiveException(USER_REQUIRED);
        if (letter == null) throw new ArchiveException(LETTER_REQUIRED);
        if (letter.getStatus() != LetterStatus.SEALED) throw new ArchiveException(LETTER_NOT_SEALED);
        if (now == null) throw new ArchiveException(ARCHIVED_AT_REQUIRED);
        return new Archive(user, letter, now);
    }
}
