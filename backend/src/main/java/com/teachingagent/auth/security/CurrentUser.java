package com.teachingagent.auth.security;

public record CurrentUser(String id, String username, String role, String name) {
}
