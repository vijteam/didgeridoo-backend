package io.github.vijteam.didgeridoo.identity.internal.service;

import io.github.vijteam.didgeridoo.identity.internal.exception.IdentityException;
import io.github.vijteam.didgeridoo.shared.ApiErrorCode;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class AccountEmail {
    private static final Logger LOG = LoggerFactory.getLogger(AccountEmail.class);
    private final AccountEmailService commands;
    private final JavaMailSender smtp;
    private final TaskExecutor executor;
    private final String from;

    AccountEmail(
            AccountEmailService commands,
            JavaMailSender smtp,
            @Qualifier("accountMailExecutor") TaskExecutor executor,
            @Value("${ACCOUNT_MAIL_FROM:no-reply@didgeridoo.test}") String from) {
        this.commands = commands;
        this.smtp = smtp;
        this.executor = executor;
        this.from = from;
    }

    public void afterRegistration(UUID userId, String remoteAddress) {
        if (commands.configured()) {
            enqueue(() -> deliver(commands.issueVerification(userId, remoteAddress).delivery()));
        }
    }

    public void resendVerification(UUID userId, String remoteAddress) {
        var request = commands.issueVerification(userId, remoteAddress);
        if (request.limited()) {
            throw new IdentityException(
                    ApiErrorCode.ACCOUNT_CODE_RATE_LIMITED, "Повторите запрос позже");
        }
        if (request.delivery() != null) {
            enqueue(() -> deliver(request.delivery()));
        }
    }

    public void requestReset(String email, String remoteAddress) {
        if (commands.reserveResetRequest(remoteAddress)) {
            enqueue(() -> deliver(commands.issueReset(email)));
        }
    }

    public void verifyEmail(UUID userId, String code) {
        rejectInvalidCode(commands.verifyEmail(userId, code));
    }

    public void resetPassword(String email, String code, String password) {
        rejectInvalidCode(commands.resetPassword(email, code, password));
    }

    // Rejected codes are reported only after the transaction commits its attempt count.
    private static void rejectInvalidCode(boolean accepted) {
        if (!accepted) {
            throw new IdentityException(ApiErrorCode.INVALID_ACCOUNT_CODE, "Код недействителен");
        }
    }

    private void enqueue(Runnable job) {
        try {
            executor.execute(
                    () -> {
                        try {
                            job.run();
                        } catch (RuntimeException failure) {
                            // SMTP exceptions may contain recipient addresses and message text.
                            LOG.warn(
                                    "Account email job failed ({})",
                                    failure.getClass().getSimpleName());
                        }
                    });
        } catch (TaskRejectedException failure) {
            LOG.warn("Account email queue is full or unavailable");
        }
    }

    private void deliver(AccountEmailService.Delivery delivery) {
        if (delivery == null) {
            return;
        }
        var message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(delivery.email());
        message.setSubject(delivery.reset() ? "Восстановление пароля" : "Подтверждение почты");
        message.setText("Код Didgeridoo: " + delivery.code() + "\nКод действует 15 минут.");
        smtp.send(message);
    }
}
