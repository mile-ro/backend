package com.example.demo.photo;

import static com.example.demo.photo.exception.PhotoErrorCode.INVALID_PURPOSE;

import com.example.demo.photo.exception.PhotoException;

/** 사진 용도. 보이는 시점이 달라 S3 key의 폴더를 나눈다. */
public enum PhotoPurpose {
    LETTER_PHOTO("photo"),     // 편지 사진: 도착 전까지 숨김
    ENVELOPE_IMAGE("envelope"), // 봉투 누끼 이미지: 지도·친구에게 바로 보임
    CHARACTER_FACE("character-face");

    private final String dir;

    PhotoPurpose(String dir) {
        this.dir = dir;
    }

    String dir() {
        return dir;
    }

    public static PhotoPurpose parse(String value) {
        for (PhotoPurpose p : values()) {
            if (p.name().equals(value)) return p;
        }
        throw new PhotoException(INVALID_PURPOSE);
    }
}
