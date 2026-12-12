package com.teachingagent.auth.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Component
@ConditionalOnProperty(prefix = "app.email", name = "provider", havingValue = "stub", matchIfMissing = true)
public class StubEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(StubEmailSender.class);

    private final ConcurrentMap<String, Delivery> latestDeliveries = new ConcurrentHashMap<>();

    @Override
    public void send(EmailMessage message) {
        Delivery delivery = new Delivery(message.to(), message.subject(), message.text(), OffsetDateTime.now());
        latestDeliveries.put(message.to(), delivery);
        log.info("Stub email sent: to={}, subject={}, body={}", delivery.to(), delivery.subject(), delivery.text());
    }

    @Override
    public String provider() {
        return "stub";
    }

    public Optional<Delivery> latestDelivery(String email) {
        return Optional.ofNullable(latestDeliveries.get(email));
    }

    public record Delivery(String to, String subject, String text, OffsetDateTime createdAt) {
    }
}
