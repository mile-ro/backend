package com.example.demo.photo;

import static com.example.demo.letter.exception.LetterErrorCode.ALREADY_SEALED;
import static com.example.demo.letter.exception.LetterErrorCode.LETTER_NOT_FOUND;
import static com.example.demo.letter.exception.LetterErrorCode.MAILBOX_CLOSED;
import static com.example.demo.letter.exception.LetterErrorCode.NOT_LETTER_OWNER;

import com.example.demo.letter.domain.Letter;
import com.example.demo.letter.domain.LetterStatus;
import com.example.demo.letter.exception.LetterException;
import com.example.demo.letter.infra.LetterDataCipher;
import com.example.demo.letter.repository.LetterRepository;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/** 편지에 붙는 사진의 업로드 주소 발급과 삭제. 내 편지이고 봉인 전, 마일맵이 열리기 전일 때만 한다. */
@Service
@RequiredArgsConstructor
public class PhotoService {

    private final LetterRepository letters;
    private final PhotoStorage storage;
    private final LetterDataCipher cipher;
    private final ObjectMapper json;
    private final Clock clock;
    private final CharacterFaces characterFaces;

    @Transactional
    public PhotoStorage.UploadUrl issueUploadUrl(Long userId, Long letterId, String purpose,
                                                 String contentType, long contentLength) {
        if (PhotoPurpose.CHARACTER_FACE.name().equals(purpose)) {
            Letter letter = letters.findByIdForUpdate(letterId).orElseThrow(() -> new LetterException(LETTER_NOT_FOUND));
            letter.requireEditableMailbox(userId, clock.instant());
            return characterFaces.issue(letterId, contentType, contentLength);
        }
        editableLetter(userId, letterId, false);
        return storage.issueUploadUrl(letterId, purpose, contentType, contentLength);
    }

    /**
     * 편지의 사진을 S3에서 지우고 letter_data에서 사진 칸(photoKey, photoLayout)을 비운다. 사진이 없으면 아무 일도 안 한다.
     * DB를 먼저 바꾸고 S3를 지워서, S3 삭제가 실패하면 트랜잭션이 되돌아가 key가 그대로 남아 다시 시도할 수 있다.
     */
    @Transactional
    public void deletePhoto(Long userId, Long letterId) {
        Letter letter = editableLetter(userId, letterId, true);
        if (letter.getLetterData() == null) return;
        if (!(json.readTree(cipher.decrypt(letter.getLetterData())) instanceof ObjectNode data)) return;
        if (!data.path("photoKey").isString()) return;
        String key = data.get("photoKey").asString();
        data.remove("photoKey");
        data.remove("photoLayout");
        letter.changeLetterData(cipher.encrypt(data.toString()), clock.instant());
        // 저장된 key를 그대로 믿지 않는다. 이 편지의 사진 폴더가 아니면 칸만 비우고 S3 객체는 건드리지 않는다.
        if (key.startsWith("letters/" + letterId + "/photo/")) storage.delete(key);
    }

    /** forUpdate=true면 행을 잠가 읽는다(letter_data를 고쳐 쓸 때). */
    private Letter editableLetter(Long userId, Long letterId, boolean forUpdate) {
        Letter letter = (forUpdate ? letters.findByIdForUpdate(letterId) : letters.findById(letterId)).orElseThrow(() -> new LetterException(LETTER_NOT_FOUND));
        if (!letter.getSender().getId().equals(userId)) throw new LetterException(NOT_LETTER_OWNER);
        if (letter.getStatus() == LetterStatus.SEALED) throw new LetterException(ALREADY_SEALED);
        // 임시 저장(PATCH)·새 초안과 같은 규칙: 열리는 시각이 지난 마일맵의 편지는 고칠 수 없다. 1:1 편지는 마일맵이 없다.
        if (letter.getMileMap() != null && !clock.instant().isBefore(letter.getMileMap().getOpensAt())) throw new LetterException(MAILBOX_CLOSED);
        return letter;
    }
}
