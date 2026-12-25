package com.mozworld.service;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Service;

/**
 * Short-lived staff portal sessions. The portal password is exchanged once for a random
 * token; the browser keeps only the token, never the password. Sessions live in memory
 * and expire after 8 hours (a backend restart signs everyone out).
 */
@Service
public class PortalSessionService {

    public record Session(String sessionId, Instant expiresAt) {}

    private static final Duration TTL = Duration.ofHours(8);
    private static final SecureRandom RANDOM = new SecureRandom();
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();

    public Map.Entry<String, Session> create() {
        purge();
        String token = random(32);
        Session s = new Session(random(12), Instant.now().plus(TTL));
        sessions.put(token, s);
        return Map.entry(token, s);
    }

    public boolean isValid(String token) {
        if (token == null || token.isBlank()) return false;
        Session s = sessions.get(token);
        if (s == null) return false;
        if (s.expiresAt().isBefore(Instant.now())) { sessions.remove(token); return false; }
        return true;
    }

    public void revoke(String token) {
        if (token != null) sessions.remove(token);
    }

    private void purge() {
        Instant now = Instant.now();
        sessions.values().removeIf(s -> s.expiresAt().isBefore(now));
    }

    private static String random(int bytes) {
        byte[] b = new byte[bytes];
        RANDOM.nextBytes(b);
        return HexFormat.of().formatHex(b);
    }
}
