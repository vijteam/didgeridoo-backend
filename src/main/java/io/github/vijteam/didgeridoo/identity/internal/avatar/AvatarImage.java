package io.github.vijteam.didgeridoo.identity.internal.avatar;

import io.github.vijteam.didgeridoo.identity.internal.exception.IdentityException;
import io.github.vijteam.didgeridoo.shared.ApiErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldValidationException;

import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

public final class AvatarImage {
    public static final int MAX_UPLOAD_BYTES = 5 * 1024 * 1024;
    private static final int SIZE = 200;
    private static final int MAX_DIMENSION = 4096;

    private AvatarImage() {}

    public static byte[] process(InputStream upload) {
        byte[] payload;
        try (upload) {
            payload = upload.readNBytes(MAX_UPLOAD_BYTES + 1);
        } catch (IOException failure) {
            throw invalidImage();
        }
        if (payload.length > MAX_UPLOAD_BYTES) {
            throw new IdentityException(
                    ApiErrorCode.PAYLOAD_TOO_LARGE, "Размер аватара не должен превышать 5 МиБ");
        }
        return encode(decode(payload));
    }

    private static BufferedImage decode(byte[] payload) {
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(payload))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw invalidImage();
            }
            var reader = readers.next();
            try {
                String format = reader.getFormatName();
                boolean png = "PNG".equalsIgnoreCase(format);
                if (!png && !"JPEG".equalsIgnoreCase(format)) {
                    throw new IdentityException(
                            ApiErrorCode.UNSUPPORTED_MEDIA_TYPE,
                            "Аватар должен быть в формате PNG или JPEG (image/png или image/jpeg)");
                }
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (Math.min(width, height) < SIZE || Math.max(width, height) > MAX_DIMENSION) {
                    throw new FieldValidationException(
                            "avatar",
                            FieldErrorCode.INVALID_DIMENSIONS,
                            "Ширина и высота аватара должны быть от 200 до 4096 пикселей");
                }
                var warned = new AtomicBoolean();
                reader.addIIOReadWarningListener((source, message) -> warned.set(true));
                BufferedImage image = reader.read(0);
                if (warned.get()) {
                    throw invalidImage();
                }
                int orientation =
                        png ? ExifOrientation.fromPng(payload) : ExifOrientation.fromJpeg(payload);
                return crop(image, orientation);
            } finally {
                reader.dispose();
            }
        } catch (IOException | IllegalArgumentException | IndexOutOfBoundsException failure) {
            throw invalidImage();
        }
    }

    private static BufferedImage crop(BufferedImage source, int orientation) {
        double side = Math.min(source.getWidth(), source.getHeight());
        var result = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        var graphics = result.createGraphics();
        try {
            graphics.setRenderingHint(
                    RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.scale(SIZE / side, SIZE / side);
            graphics.transform(orientationTransform(orientation, side));
            graphics.translate((side - source.getWidth()) / 2, (side - source.getHeight()) / 2);
            graphics.drawImage(source, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return result;
    }

    private static AffineTransform orientationTransform(int orientation, double side) {
        return switch (orientation) {
            case 2 -> new AffineTransform(-1, 0, 0, 1, side, 0);
            case 3 -> new AffineTransform(-1, 0, 0, -1, side, side);
            case 4 -> new AffineTransform(1, 0, 0, -1, 0, side);
            case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);
            case 6 -> new AffineTransform(0, 1, -1, 0, side, 0);
            case 7 -> new AffineTransform(0, -1, -1, 0, side, side);
            case 8 -> new AffineTransform(0, -1, 1, 0, 0, side);
            default -> new AffineTransform();
        };
    }

    private static byte[] encode(BufferedImage image) {
        var png = new ByteArrayOutputStream();
        try {
            if (!ImageIO.write(image, "PNG", png)) {
                throw new IllegalStateException("PNG writer is not available");
            }
            return png.toByteArray();
        } catch (IOException failure) {
            throw new IllegalStateException("Could not encode processed avatar", failure);
        }
    }

    private static FieldValidationException invalidImage() {
        return new FieldValidationException(
                "avatar",
                FieldErrorCode.INVALID_IMAGE,
                "Файл не является корректным изображением PNG или JPEG");
    }
}
