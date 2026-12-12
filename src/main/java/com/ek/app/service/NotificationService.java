package com.ek.app.service;

import java.util.List;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationService {

    private final ObjectProvider<JavaMailSender> mailSender;

    @Value("${alert.recipients:}")
    private String recipients;

    @Value("${spring.mail.username:}")
    private String mailUsername;

    @Value("${agent.test-mail:false}")
    private boolean testMailOnStart;

    /** With agent.test-mail=true, sends one test email at start-up so the mail settings can be checked. */
    @EventListener(ApplicationReadyEvent.class)
    void sendTestMailIfRequested() {
        if (testMailOnStart) {
            log.info(sendTest());
        }
    }

    /** @return a one-line human-readable result */
    public String sendTest() {
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null || mailUsername.isBlank()) {
            return "TEST MAIL NOT SENT: set MAIL_USERNAME and MAIL_PASSWORD (Gmail app password) - mail is not configured";
        }
        if (recipients == null || recipients.isBlank()) {
            return "TEST MAIL NOT SENT: alert.recipients is empty";
        }
        try {
            SimpleMailMessage mail = new SimpleMailMessage();
            mail.setTo(recipients.split(","));
            mail.setFrom(mailUsername);
            mail.setSubject("Flipkart Agent - test email");
            mail.setText("This is a test email from the Flipkart fulfilment agent. Alerts will arrive here.");
            sender.send(mail);
            return "TEST MAIL SENT to " + recipients;
        } catch (Exception e) {
            return "TEST MAIL FAILED: " + e.getMessage();
        }
    }

    /**
     * Sends an email with one attachment. Unlike {@link #notifyAdmin} this throws on failure, so the caller
     * knows the mail did not go out.
     */
    public void sendWithAttachment(List<String> to, String subject, String text, String fileName, byte[] content) {
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null || mailUsername.isBlank()) {
            throw new IllegalStateException("Mail is not configured: set MAIL_USERNAME and MAIL_PASSWORD (Gmail app password)");
        }
        if (to == null || to.isEmpty()) {
            throw new IllegalStateException("No recipients configured");
        }
        try {
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(mailUsername);
            helper.setTo(to.toArray(new String[0]));
            helper.setSubject(subject);
            helper.setText(text);
            helper.addAttachment(fileName, new ByteArrayResource(content));
            sender.send(message);
            log.info("Email '{}' sent to {} with attachment {}", subject, to, fileName);
        } catch (MessagingException e) {
            throw new IllegalStateException("Could not build the email: " + e.getMessage(), e);
        }
    }

    public void notifyAdmin(String message) {
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null || recipients == null || recipients.isBlank()) {
            log.warn("Mail is not configured; alert not emailed: {}", message);
            return;
        }
        try {
            SimpleMailMessage mail = new SimpleMailMessage();
            mail.setTo(recipients.split(","));
            mail.setFrom(mailUsername.isBlank() ? System.getProperty("mail.from", "noreply@localhost") : mailUsername);
            mail.setSubject("Flipkart Agent Alert");
            mail.setText(message);
            sender.send(mail);
            log.info("Notification sent: {}", message);
        } catch (Exception e) {
            log.error("Failed to send notification", e);
        }
    }
}
