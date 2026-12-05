package com.example.demo.photo;

import static com.example.demo.letter.exception.LetterErrorCode.ALREADY_SEALED;
import static com.example.demo.letter.exception.LetterErrorCode.LETTER_NOT_FOUND;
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

/** 편지에 붙는 사진의 업로드 주소 발급과 삭제. 내 편지이고 봉인 전일 때만 한다. */
@Service
@RequiredArgsConstructor
public class PhotoService {

    private final LetterRepository letters;
    private final PhotoStorage storage;
    private final LetterDataCipher cipher;
    private final ObjectMapper json;
    private final Clock clock;

    @Transactional(readOnly = true)
    public PhotoStorage.UploadUrl issueUploadUrl(Long userId, Long letterId, String purpose,
                                                 String contentType, long contentLength) {
        editableLetter(userId, letterId);
        return storage.issueUploadUrl(letterId, purpose, contentType, contentLength);
    }

    /**
     * 편지의 사진을 S3에서 지우고 letter_data에서 사진 칸(photoKey, photoLayout)을 비운다. 사진이 없으면 아무 일도 안 한다.
     * DB를 먼저 바꾸고 S3를 지워서, S3 삭제가 실패하면 트랜잭션이 되돌아가 key가 그대로 남아 다시 시도할 수 있다.
     */
    @Transactional
    public void deletePhoto(Long userId, Long letterId) {
        Letter letter = editableLetter(userId, letterId);
        if (letter.getLetterData() == null) return;
        ObjectNode data = (ObjectNode) json.readTree(cipher.decrypt(letter.getLetterData()));
        if (!data.path("photoKey").isString()) return;
        String key = data.get("photoKey").asString();
        data.remove("photoKey");
        data.remove("photoLayout");
        letter.changeLetterData(cipher.encrypt(data.toString()), clock.instant());
        storage.delete(key);
    }

    private Letter editableLetter(Long userId, Long letterId) {
        Letter letter = letters.findById(letterId).orElseThrow(() -> new LetterException(LETTER_NOT_FOUND));
        if (!letter.getSender().getId().equals(userId)) throw new LetterException(NOT_LETTER_OWNER);
        if (letter.getStatus() == LetterStatus.SEALED) throw new LetterException(ALREADY_SEALED);
        return letter;
    }
}
