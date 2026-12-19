package com.example.demo.photo;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "character_face_uploads")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class CharacterFaceUpload {

    @Id
    @Column(columnDefinition = "text")
    private String uploadKey;

    @Column(nullable = false)
    private Long letterId;

    private Instant stagingUntil;
    private Instant deleteAfter;
    private boolean used;

    CharacterFaceUpload(String uploadKey, Long letterId, Instant expiresAt) {
        this.uploadKey = uploadKey;
        this.letterId = letterId;
        this.stagingUntil = expiresAt;
        this.deleteAfter = expiresAt;
    }

    static String storedKey(String uploadKey) {
        return uploadKey.replace("/character-face/", "/character-face-stored/");
    }

    static String uploadKey(String storedKey) {
        return storedKey.replace("/character-face-stored/", "/character-face/");
    }

    void markUsed() {
        used = true;
        deleteAfter = null;
    }

    void retire(Instant deleteAfter) {
        this.deleteAfter = deleteAfter;
    }

    void stagingDeleted() {
        stagingUntil = null;
    }

    void storedDeleted() {
        deleteAfter = null;
    }
}
