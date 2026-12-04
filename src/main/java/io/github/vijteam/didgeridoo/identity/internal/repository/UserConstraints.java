package io.github.vijteam.didgeridoo.identity.internal.repository;

import org.hibernate.exception.ConstraintViolationException;

public final class UserConstraints {
    public static final String UNIQUE_USERNAME = "users_username_key";
    public static final String UNIQUE_EMAIL = "users_email_key";

    private UserConstraints() {}

    public static boolean isUniqueViolation(Throwable failure, String constraint) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation
                    && "23505".equals(violation.getSQLState())
                    && constraint.equals(violation.getConstraintName())) {
                return true;
            }
        }
        return false;
    }
}
