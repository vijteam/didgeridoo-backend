package io.github.vijteam.didgeridoo.identity.internal.avatar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.vijteam.didgeridoo.identity.internal.exception.IdentityException;
import io.github.vijteam.didgeridoo.shared.ApiErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldValidationException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;

import javax.imageio.ImageIO;

class AvatarImageTest {
    @ParameterizedTest
    @ValueSource(strings = {"jpeg", "png"})
    void appliesExifOrientationAndCropsAndStripsMetadata(String format) throws Exception {
        var source = new BufferedImage(400, 240, BufferedImage.TYPE_INT_RGB);
        var graphics = source.createGraphics();
        try {
            graphics.setColor(Color.GREEN);
            graphics.fillRect(0, 0, 400, 240);
            graphics.setColor(Color.RED);
            graphics.fillRect(80, 0, 120, 240);
            graphics.setColor(Color.BLUE);
            graphics.fillRect(200, 0, 120, 240);
        } finally {
            graphics.dispose();
        }
        byte[] input = withOrientation(encode(source, format), format, 6);
        assertThat(
                        "png".equals(format)
                                ? ExifOrientation.fromPng(input)
                                : ExifOrientation.fromJpeg(input))
                .isEqualTo(6);
        byte[] output = AvatarImage.process(new ByteArrayInputStream(input));

        var result = ImageIO.read(new ByteArrayInputStream(output));
        assertThat(result.getWidth()).isEqualTo(200);
        assertThat(result.getHeight()).isEqualTo(200);
        assertThat(new Color(result.getRGB(10, 10)).getRed()).isGreaterThan(230);
        assertThat(new Color(result.getRGB(10, 190)).getBlue()).isGreaterThan(230);
        assertThat(new String(output, StandardCharsets.ISO_8859_1)).doesNotContain("eXIf", "Exif");
    }

    @ParameterizedTest
    @ValueSource(ints = {199, 4097})
    void rejectsOutOfRangeDimensionsFromHeaderBeforeReadingPixels(int width) throws Exception {
        byte[] valid = encode(new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB), "png");
        var header = ByteBuffer.allocate(33).put(valid, 0, 33);
        header.putInt(16, width);
        CRC32 crc = new CRC32();
        crc.update(header.array(), 12, 17);
        header.putInt(29, (int) crc.getValue());
        assertFieldCode(header.array(), FieldErrorCode.INVALID_DIMENSIONS);
    }

    @Test
    void rejectsUnsupportedAndMalformedImages() throws Exception {
        byte[] gif = encode(new BufferedImage(240, 240, BufferedImage.TYPE_INT_RGB), "gif");
        assertThatThrownBy(() -> AvatarImage.process(new ByteArrayInputStream(gif)))
                .isInstanceOfSatisfying(
                        IdentityException.class,
                        failure ->
                                assertThat(failure.getCode())
                                        .isEqualTo(ApiErrorCode.UNSUPPORTED_MEDIA_TYPE));
        assertFieldCode(new byte[] {1, 2, 3}, FieldErrorCode.INVALID_IMAGE);
    }

    private static void assertFieldCode(byte[] input, FieldErrorCode code) {
        assertThatThrownBy(() -> AvatarImage.process(new ByteArrayInputStream(input)))
                .isInstanceOfSatisfying(
                        FieldValidationException.class,
                        failure ->
                                assertThat(failure.getViolations().getFirst().code())
                                        .isEqualTo(code));
    }

    private static byte[] encode(BufferedImage source, String format) throws Exception {
        var output = new ByteArrayOutputStream();
        assertThat(ImageIO.write(source, format, output)).isTrue();
        return output.toByteArray();
    }

    private static byte[] withOrientation(byte[] image, String format, int orientation)
            throws Exception {
        byte[] tiff =
                ByteBuffer.allocate(26)
                        .putShort((short) 0x4d4d)
                        .putShort((short) 42)
                        .putInt(8)
                        .putShort((short) 1)
                        .putShort((short) 0x0112)
                        .putShort((short) 3)
                        .putInt(1)
                        .putShort((short) orientation)
                        .putShort((short) 0)
                        .putInt(0)
                        .array();
        var output = new ByteArrayOutputStream();
        if ("png".equals(format)) {
            output.write(image, 0, 33);
            byte[] chunk =
                    ByteBuffer.allocate(4 + tiff.length).putInt(0x65584966).put(tiff).array();
            CRC32 crc = new CRC32();
            crc.update(chunk);
            output.write(ByteBuffer.allocate(4).putInt(tiff.length).array());
            output.write(chunk);
            output.write(ByteBuffer.allocate(4).putInt((int) crc.getValue()).array());
            output.write(image, 33, image.length - 33);
        } else {
            output.write(image, 0, 2);
            output.write(
                    ByteBuffer.allocate(10)
                            .putShort((short) 0xffe1)
                            .putShort((short) (8 + tiff.length))
                            .putInt(0x45786966)
                            .putShort((short) 0)
                            .array());
            output.write(tiff);
            output.write(image, 2, image.length - 2);
        }
        return output.toByteArray();
    }
}
