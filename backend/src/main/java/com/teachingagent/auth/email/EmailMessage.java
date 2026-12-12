package com.teachingagent.auth.email;

public record EmailMessage(
        String to,
        String subject,
        String text
) {
}
