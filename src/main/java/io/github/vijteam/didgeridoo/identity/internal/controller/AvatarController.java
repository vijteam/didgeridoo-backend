package io.github.vijteam.didgeridoo.identity.internal.controller;

import io.github.vijteam.didgeridoo.identity.internal.avatar.AvatarImage;
import io.github.vijteam.didgeridoo.identity.internal.avatar.AvatarService;
import io.github.vijteam.didgeridoo.identity.internal.avatar.AvatarUrls;
import io.github.vijteam.didgeridoo.identity.internal.dto.UserResponse;
import io.github.vijteam.didgeridoo.identity.internal.exception.IdentityException;
import io.github.vijteam.didgeridoo.shared.ApiErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldErrorCode;
import io.github.vijteam.didgeridoo.shared.FieldValidationException;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@RestController
public class AvatarController {
    private static final String OWN_AVATAR = "/api/v1/profiles/me/avatar";
    private final AvatarService avatars;
    private final AvatarUrls urls;

    public AvatarController(AvatarService avatars, AvatarUrls urls) {
        this.avatars = avatars;
        this.urls = urls;
    }

    @PutMapping(value = OWN_AVATAR, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UserResponse replace(
            @AuthenticationPrincipal UUID owner,
            @RequestParam(name = "avatar", required = false) List<MultipartFile> uploads) {
        if (uploads == null || uploads.isEmpty()) {
            throw new FieldValidationException(
                    "avatar", FieldErrorCode.REQUIRED, "Необходимо выбрать изображение");
        }
        if (uploads.size() != 1) {
            throw new FieldValidationException(
                    "avatar", FieldErrorCode.INVALID_IMAGE, "Передайте одно изображение");
        }
        try {
            byte[] png = AvatarImage.process(uploads.getFirst().getInputStream());
            return UserResponse.from(avatars.replace(owner, png), urls);
        } catch (IOException failure) {
            throw new FieldValidationException(
                    "avatar", FieldErrorCode.INVALID_IMAGE, "Не удалось прочитать изображение");
        }
    }

    @DeleteMapping(OWN_AVATAR)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal UUID owner) {
        avatars.delete(owner);
    }

    @GetMapping(AvatarUrls.PATH + "/{owner}/{key}.png")
    public ResponseEntity<byte[]> read(@PathVariable String owner, @PathVariable String key) {
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .cacheControl(CacheControl.noStore())
                .body(avatars.read(avatarId(owner), avatarId(key)));
    }

    private static UUID avatarId(String key) {
        try {
            UUID id = UUID.fromString(key);
            if (!id.toString().equals(key)) {
                throw new IllegalArgumentException("Noncanonical UUID");
            }
            return id;
        } catch (IllegalArgumentException failure) {
            throw new IdentityException(ApiErrorCode.NOT_FOUND, "Аватар не найден");
        }
    }
}
