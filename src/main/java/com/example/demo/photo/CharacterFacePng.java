package com.example.demo.photo;

import static com.example.demo.photo.exception.PhotoErrorCode.INVALID_CHARACTER_FACE;

import com.example.demo.photo.exception.PhotoException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.regex.Pattern;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

final class CharacterFacePng {

    static final String CONTENT_TYPE = "image/png";
    static final int MAX_BYTES = 1_048_576;
    private static final int MAX_EDGE = 200;
    private static final long SIGNATURE = 0x89504e470d0a1a0aL;
    private static final int IEND = 0x49454e44;
    static final String UUID_PNG = "[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}\\.png";
    private static final Pattern UPLOAD_KEY = Pattern.compile("letters/[1-9][0-9]*/character-face/" + UUID_PNG);

    private CharacterFacePng() {}

    static boolean isUploadKey(long letterId, String key) {
        return key.startsWith("letters/" + letterId + "/character-face/") && UPLOAD_KEY.matcher(key).matches();
    }

    static void validateDeclaration(String contentType, long length) {
        if (!CONTENT_TYPE.equals(contentType) || length <= 0 || length > MAX_BYTES) {
            throw new PhotoException(INVALID_CHARACTER_FACE);
        }
    }

    static void validate(byte[] bytes) {
        if (!hasValidChunks(bytes)) throw new PhotoException(INVALID_CHARACTER_FACE);

        var reader = ImageIO.getImageReadersByFormatName("png").next();
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            reader.setInput(input, true, true);
            int width = reader.getWidth(0);
            int height = reader.getHeight(0);
            if (width < 1 || width > MAX_EDGE || height < 1 || height > MAX_EDGE) {
                throw new PhotoException(INVALID_CHARACTER_FACE);
            }
            var image = reader.read(0);
            if (image.getColorModel().hasAlpha()) {
                for (int y = 0; y < height; y++) {
                    for (int x = 0; x < width; x++) {
                        if ((image.getRGB(x, y) >>> 24) < 255) return;
                    }
                }
            }
        } catch (IOException | IllegalArgumentException | IndexOutOfBoundsException e) {
            throw new PhotoException(INVALID_CHARACTER_FACE);
        } finally {
            reader.dispose();
        }
        throw new PhotoException(INVALID_CHARACTER_FACE);
    }

    /** ImageIO가 무시하는 청크 CRC와 마지막 IEND까지 확인한다. */
    private static boolean hasValidChunks(byte[] bytes) {
        ByteBuffer data = ByteBuffer.wrap(bytes);
        if (data.remaining() < Long.BYTES || data.getLong() != SIGNATURE) return false;
        CRC32 crc = new CRC32();
        while (data.remaining() >= 12) {
            int length = data.getInt();
            if (length < 0 || length > data.remaining() - 8) return false;
            int offset = data.position();
            int type = data.getInt();
            data.position(data.position() + length);
            crc.reset();
            crc.update(bytes, offset, Integer.BYTES + length);
            if ((int) crc.getValue() != data.getInt()) return false;
            if (type == IEND) return length == 0 && !data.hasRemaining();
        }
        return false;
    }
}
