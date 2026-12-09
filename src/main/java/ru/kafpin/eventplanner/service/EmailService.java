package ru.kafpin.eventplanner.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

/** SMTP-транспорт. Ошибки передаются обработчику очереди для повторной отправки. */
@Service
class EmailService {
    private final JavaMailSender mailSender;
    private final String sender;

    EmailService(JavaMailSender mailSender, @Value("${application.notifications.email-from}") String sender) {
        this.mailSender = mailSender;
        this.sender = sender;
    }

    boolean isEnabled() {
        return !sender.isBlank();
    }

    void sendEmail(String to, String subject, String text) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(sender);
        message.setTo(to);
        message.setSubject(subject);
        message.setText(text);
        mailSender.send(message);
    }
}

