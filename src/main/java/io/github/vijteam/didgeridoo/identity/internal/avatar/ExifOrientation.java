package io.github.vijteam.didgeridoo.identity.internal.avatar;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class ExifOrientation {
    private static final int PNG_EXIF = 0x65584966;
    private static final int PNG_END = 0x49454e44;
    private static final int JPEG_APP1 = 0xe1;
    private static final int ORIENTATION_TAG = 0x0112;

    private ExifOrientation() {}

    static int fromPng(byte[] payload) {
        var data = ByteBuffer.wrap(payload);
        int start = 8;
        while (start <= payload.length - 12) {
            int length = data.getInt(start);
            if (length < 0 || length > payload.length - start - 12) {
                break;
            }
            int type = data.getInt(start + 4);
            if (type == PNG_EXIF) {
                return fromTiff(payload, start + 8, length);
            }
            if (type == PNG_END) {
                break;
            }
            start += 12 + length;
        }
        return 1;
    }

    static int fromJpeg(byte[] payload) {
        var data = ByteBuffer.wrap(payload);
        int start = 2;
        while (start < payload.length && unsigned(payload[start++]) == 0xff) {
            while (start < payload.length && unsigned(payload[start]) == 0xff) {
                start++;
            }
            if (start >= payload.length) {
                break;
            }
            int marker = unsigned(payload[start++]);
            if (marker == 0xda || marker == 0xd9 || start > payload.length - 2) {
                break;
            }
            int length = Short.toUnsignedInt(data.getShort(start));
            if (length < 2 || length > payload.length - start) {
                break;
            }
            if (marker == JPEG_APP1
                    && length >= 8
                    && data.getInt(start + 2) == 0x45786966
                    && data.getShort(start + 6) == 0) {
                return fromTiff(payload, start + 8, length - 8);
            }
            start += length;
        }
        return 1;
    }

    private static int fromTiff(byte[] payload, int start, int length) {
        if (length < 8) {
            return 1;
        }
        var tiff = ByteBuffer.wrap(payload, start, length).slice();
        int marker = Short.toUnsignedInt(tiff.getShort(0));
        if (marker == 0x4949) {
            tiff.order(ByteOrder.LITTLE_ENDIAN);
        } else if (marker != 0x4d4d) {
            return 1;
        }
        int offset = tiff.getInt(4);
        if (tiff.getShort(2) != 42 || offset < 8 || offset > length - 2) {
            return 1;
        }
        int entries = Short.toUnsignedInt(tiff.getShort(offset));
        int entry = offset + 2;
        if (entries > (length - entry) / 12) {
            return 1;
        }
        for (int i = 0; i < entries; i++, entry += 12) {
            if (tiff.getShort(entry) == ORIENTATION_TAG
                    && tiff.getShort(entry + 2) == 3
                    && tiff.getInt(entry + 4) == 1) {
                int orientation = Short.toUnsignedInt(tiff.getShort(entry + 8));
                return orientation >= 1 && orientation <= 8 ? orientation : 1;
            }
        }
        return 1;
    }

    private static int unsigned(byte value) {
        return Byte.toUnsignedInt(value);
    }
}
