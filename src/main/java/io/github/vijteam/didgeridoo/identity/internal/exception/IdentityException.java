package io.github.vijteam.didgeridoo.identity.internal.exception;

import io.github.vijteam.didgeridoo.shared.ApiErrorCode;
import io.github.vijteam.didgeridoo.shared.ApplicationException;

public final class IdentityException extends ApplicationException {
    public IdentityException(ApiErrorCode code, String message) {
        super(code, message);
    }
}
