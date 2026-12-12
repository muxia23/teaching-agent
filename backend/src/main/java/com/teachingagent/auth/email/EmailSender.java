package com.teachingagent.auth.email;

public interface EmailSender {

    void send(EmailMessage message);

    String provider();
}
