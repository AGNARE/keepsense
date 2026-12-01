package com.keepsense.notifications.service;

import com.keepsense.shared.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * E-mail канал (FR-NTF-1). Включается флагом {@code keepsense.mail.enabled}; если канал выключен или SMTP не
 * настроен, письмо не отправляется, а факт пишется в лог — уведомление остаётся in-app и интерфейс не врёт о
 * доставке.
 */
@Component
public class MailGateway {

    private static final Logger log = LoggerFactory.getLogger(MailGateway.class);

    private final ObjectProvider<JavaMailSender> mailSender;
    private final AppProperties properties;

    public MailGateway(ObjectProvider<JavaMailSender> mailSender, AppProperties properties) {
        this.mailSender = mailSender;
        this.properties = properties;
    }

    /** Включён ли канал: и флаг, и реально доступный отправитель. */
    public boolean enabled() {
        return properties.getMail().isEnabled() && mailSender.getIfAvailable() != null;
    }

    /**
     * Отправить письмо.
     *
     * @return {@code true} только если письмо действительно передано отправителю
     */
    public boolean send(String to, String subject, String text) {
        if (to == null || to.isBlank()) {
            return false;
        }
        if (!properties.getMail().isEnabled()) {
            log.debug("E-mail выключен (keepsense.mail.enabled=false): письмо «{}» для {} не отправлено", subject, to);
            return false;
        }
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null) {
            log.warn("SMTP не настроен: письмо «{}» для {} не отправлено, уведомление осталось в приложении", subject, to);
            return false;
        }
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(properties.getMail().getFrom());
            message.setTo(to);
            message.setSubject(subject);
            message.setText(text);
            sender.send(message);
            return true;
        } catch (RuntimeException failure) {
            log.warn("Письмо «{}» для {} не отправлено: {}", subject, to, failure.getMessage());
            return false;
        }
    }
}
