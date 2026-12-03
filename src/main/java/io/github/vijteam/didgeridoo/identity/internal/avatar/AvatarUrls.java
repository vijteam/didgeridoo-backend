package io.github.vijteam.didgeridoo.identity.internal.avatar;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.UUID;

@Component
public class AvatarUrls {
    public static final String PATH = "/api/v1/avatars";
    private final String base;

    AvatarUrls(
            @Value("${AVATAR_PUBLIC_BASE_URL:http://localhost:${APP_PORT:8080}}")
                    String configured) {
        URI uri = URI.create(configured);
        if (!("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                || uri.getHost() == null
                || uri.getUserInfo() != null
                || uri.getQuery() != null
                || uri.getFragment() != null) {
            throw new IllegalArgumentException(
                    "AVATAR_PUBLIC_BASE_URL must be an absolute HTTP(S) base URL");
        }
        base = uri.toASCIIString().replaceFirst("/+$", "");
    }

    public String forUser(UUID userId, String key) {
        return key == null ? null : base + PATH + "/" + userId + "/" + key + ".png";
    }
}
