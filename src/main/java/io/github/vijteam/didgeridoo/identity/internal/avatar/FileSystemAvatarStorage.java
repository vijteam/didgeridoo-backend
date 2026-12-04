package io.github.vijteam.didgeridoo.identity.internal.avatar;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Optional;
import java.util.UUID;

@Component
class FileSystemAvatarStorage implements AvatarStorage {
    private static final int MAX_STORED_BYTES = 1024 * 1024;
    private final Path directory;

    FileSystemAvatarStorage(
            @Value("${AVATAR_STORAGE_DIRECTORY:./.avatar-storage}") String directory) {
        this.directory = Path.of(directory).toAbsolutePath().normalize();
    }

    @Override
    public void store(UUID key, byte[] png) throws IOException {
        Files.createDirectories(directory);
        checkWritable();
        Path target = path(key);
        boolean created = false;
        try (var output =
                Files.newOutputStream(
                        target, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            created = true;
            output.write(png);
        } catch (IOException failure) {
            if (created) {
                try {
                    Files.deleteIfExists(target);
                } catch (IOException cleanup) {
                    failure.addSuppressed(cleanup);
                }
            }
            throw failure;
        }
    }

    @Override
    public Optional<byte[]> read(UUID key) throws IOException {
        requireDirectory();
        try (var input = Files.newInputStream(path(key), LinkOption.NOFOLLOW_LINKS)) {
            byte[] png = input.readNBytes(MAX_STORED_BYTES + 1);
            if (png.length > MAX_STORED_BYTES) {
                throw new IOException("Stored avatar exceeds its output limit");
            }
            return Optional.of(png);
        } catch (NoSuchFileException missing) {
            requireDirectory();
            return Optional.empty();
        }
    }

    @Override
    public void checkWritable() throws IOException {
        requireDirectory();
        if (!Files.isWritable(directory)) {
            throw new IOException("Avatar storage is not writable");
        }
    }

    @Override
    public void delete(UUID key) throws IOException {
        checkWritable();
        Files.deleteIfExists(path(key));
    }

    private void requireDirectory() throws IOException {
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Avatar storage directory is not available");
        }
    }

    private Path path(UUID key) {
        return directory.resolve(key + ".png");
    }
}
