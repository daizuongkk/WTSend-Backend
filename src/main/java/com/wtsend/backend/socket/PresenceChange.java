package com.wtsend.backend.socket;

public record PresenceChange(String userId, boolean online) {
}
