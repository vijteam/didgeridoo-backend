package io.github.vijteam.didgeridoo.identity.api;

import java.util.UUID;

/** Internal Java entry point for the Identity account deletion use case. */
public interface AccountDeletionWorkflow {
    /**
     * Joins the caller's writable READ COMMITTED database transaction after Identity verifies the
     * session, CSRF token and current password for this account. Identity may lock the account with
     * FOR NO KEY UPDATE for the password check. It must leave the FOR UPDATE lock to {@link
     * AccountRecord#lockForDeletion} so memberships and tasks can be locked first. Failures roll
     * back the whole transaction. Identity handles session revocation after database commit.
     */
    void deleteAfterReauthentication(UUID userId, AccountRecord account);

    interface AccountRecord {
        /** Locks the existing user row with FOR UPDATE in the caller's transaction or throws. */
        void lockForDeletion(UUID userId);

        /** Deletes the locked user row in the same transaction or throws. */
        void delete(UUID userId);
    }
}
