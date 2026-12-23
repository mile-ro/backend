package com.example.demo.photo;

import static com.example.demo.photo.exception.PhotoErrorCode.INVALID_CHARACTER_FACE_KEY;

import com.example.demo.letter.domain.Letter;
import com.example.demo.letter.repository.LetterRepository;
import com.example.demo.photo.exception.PhotoException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
@Slf4j
public class CharacterFaces {

    private static final Duration ATTACH_WINDOW = Duration.ofHours(24);
    private static final PageRequest CLEANUP_PAGE = PageRequest.ofSize(100);

    private final CharacterFaceUploadRepository uploads;
    private final LetterRepository letters;
    private final PhotoStorage storage;
    private final PhotoReadUrls readUrls;
    private final Clock clock;
    private final TransactionTemplate tx;

    PhotoStorage.UploadUrl issue(Long letterId, String contentType, long length) {
        PhotoStorage.UploadUrl url = storage.issueUploadUrl(letterId, PhotoPurpose.CHARACTER_FACE.name(), contentType, length);
        uploads.save(new CharacterFaceUpload(url.key(), letterId, clock.instant().plus(ATTACH_WINDOW)));
        return url;
    }

    /** 호출자는 편지 행을 잠근 뒤 편집 권한을 확인한다. */
    public void attach(Letter letter, String uploadKey) {
        if (!CharacterFacePng.isUploadKey(letter.getId(), uploadKey)) {
            throw new PhotoException(INVALID_CHARACTER_FACE_KEY);
        }
        String storedKey = CharacterFaceUpload.storedKey(uploadKey);
        if (storedKey.equals(letter.getCharacterFaceKey())) return;

        CharacterFaceUpload upload = uploads.findById(uploadKey)
                .filter(u -> u.getLetterId().equals(letter.getId()) && !u.isUsed()
                        && !due(u.getStagingUntil(), clock.instant()))
                .orElseThrow(() -> new PhotoException(INVALID_CHARACTER_FACE_KEY));

        storage.storeCharacterFace(uploadKey, storedKey);
        detach(letter);
        letter.changeCharacterFace(storedKey, clock.instant());
        upload.markUsed();
    }

    /** 호출자가 잠근 편지에서 연결을 제거하고, 기존 읽기 URL의 만료까지 객체를 보관한다. */
    public void detach(Letter letter) {
        String storedKey = letter.getCharacterFaceKey();
        if (storedKey == null) return;
        Instant now = clock.instant();
        CharacterFaceUpload upload = uploads.findById(CharacterFaceUpload.uploadKey(storedKey)).orElseThrow();
        upload.retire(now.plus(readUrls.ttl()));
        letter.changeCharacterFace(null, now);
    }

    @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT1M")
    void cleanExpired() {
        Instant now = clock.instant();
        String afterKey = "";
        List<CharacterFaceUploadRepository.CleanupCandidate> page;
        do {
            page = uploads.findDue(now, afterKey, CLEANUP_PAGE);
            for (var candidate : page) {
                afterKey = candidate.getUploadKey();
                try {
                    tx.executeWithoutResult(status -> clean(candidate, now));
                } catch (RuntimeException e) {
                    log.warn("캐릭터 얼굴 정리에 실패했습니다. 편지 ID={}", candidate.getLetterId(), e);
                }
            }
        } while (page.size() == CLEANUP_PAGE.getPageSize());
    }

    private void clean(CharacterFaceUploadRepository.CleanupCandidate candidate, Instant now) {
        Letter letter = letters.findByIdIncludingDeletedForUpdate(candidate.getLetterId()).orElse(null); // 휴지통 편지의 임시 파일도 정리한다
        if (letter == null) return;
        CharacterFaceUpload upload = uploads.findById(candidate.getUploadKey()).orElse(null);
        if (upload == null) return;

        String storedKey = CharacterFaceUpload.storedKey(upload.getUploadKey());
        boolean linked = storedKey.equals(letter.getCharacterFaceKey());
        if (due(upload.getStagingUntil(), now)) {
            storage.delete(upload.getUploadKey());
            upload.stagingDeleted();
        }
        if (!linked && due(upload.getDeleteAfter(), now)) {
            storage.delete(storedKey);
            upload.storedDeleted();
        }
        if (!linked && upload.getStagingUntil() == null && upload.getDeleteAfter() == null) {
            uploads.delete(upload);
        }
    }

    private static boolean due(Instant deadline, Instant now) {
        return deadline != null && !now.isBefore(deadline);
    }
}
