package com.mozworld.controller;

import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.mozworld.entity.ContactEntity;
import com.mozworld.repo.ContactRepository;
import com.mozworld.service.EmailService;
import com.mozworld.service.PortalSessionService;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Contact page messages: the public form saves here and emails the team;
 * the staff portal lists them and marks them Contacted / Closed.
 */
@RestController
@RequestMapping("/api/contacts")
public class ContactController {

    private static final Set<String> STATUSES = Set.of("New", "Contacted", "Closed");
    private static final Pattern PHONE = Pattern.compile("^[6-9]\\d{9}$");
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$");

    // At most 5 messages per address in 10 minutes, so the form can't be used to flood the inbox.
    private static final int RATE_MAX = 5;
    private static final long RATE_WINDOW_MS = 10 * 60 * 1000L;
    private final Map<String, Deque<Long>> recent = new ConcurrentHashMap<>();

    private final ContactRepository repo;
    private final EmailService emailService;
    private final PortalSessionService sessions;

    public ContactController(ContactRepository repo, EmailService emailService, PortalSessionService sessions) {
        this.repo = repo;
        this.emailService = emailService;
        this.sessions = sessions;
    }

    // ── Public: website contact form ─────────────────────────────────
    @PostMapping
    public ResponseEntity<Map<String, Object>> create(@RequestBody Map<String, String> body, HttpServletRequest request) {
        // Hidden "website" field: people never fill it, bots usually do. Pretend success.
        if (!blank(body.get("website"))) return ResponseEntity.ok(Map.of("ok", true));

        String name = trim(body.get("name"));
        String phone = trim(body.get("phone")).replaceAll("\\D", "");
        if (phone.length() == 12 && phone.startsWith("91")) phone = phone.substring(2);
        String email = trim(body.get("email"));
        String topic = trim(body.get("topic"));
        String message = trim(body.get("message"));

        String error = null;
        if (name.length() < 2 || name.length() > 80) error = "Please enter your name.";
        else if (!PHONE.matcher(phone).matches()) error = "Please enter a valid 10-digit mobile number.";
        else if (!email.isEmpty() && (email.length() > 150 || !EMAIL.matcher(email).matches())) error = "Please enter a valid email address.";
        else if (message.length() < 5) error = "Please write a short message.";
        else if (message.length() > 1000) error = "Your message is too long (1000 characters max).";
        if (error != null) return ResponseEntity.badRequest().body(Map.of("error", error));

        if (rateLimited(clientIp(request))) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of("error", "You have sent several messages already. Please call or WhatsApp us instead."));
        }

        ContactEntity c = new ContactEntity();
        c.setName(name);
        c.setPhone(phone);
        c.setEmail(email.isEmpty() ? null : email);
        c.setTopic(topic.isEmpty() ? "General" : topic.length() > 80 ? topic.substring(0, 80) : topic);
        c.setMessage(message);
        c.setStatus("New");
        c.setCreatedDate(LocalDateTime.now());
        ContactEntity saved = repo.save(c);

        emailService.sendContactNotification(saved);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("ok", true, "id", saved.getId()));
    }

    // ── Staff portal ─────────────────────────────────────────────────
    @GetMapping
    public ResponseEntity<?> list(@RequestHeader(value = "Authorization", required = false) String auth) {
        if (!sessions.isValid(bearer(auth))) return unauthorized();
        List<ContactEntity> all = repo.findAllByOrderByCreatedDateDesc();
        return ResponseEntity.ok(all);
    }

    @PutMapping("/{id}/status")
    public ResponseEntity<?> status(@PathVariable Long id, @RequestBody Map<String, String> body,
                                    @RequestHeader(value = "Authorization", required = false) String auth) {
        if (!sessions.isValid(bearer(auth))) return unauthorized();
        String status = trim(body.get("status"));
        if (!STATUSES.contains(status)) return ResponseEntity.badRequest().body(Map.of("error", "Unknown status"));
        return repo.findById(id).<ResponseEntity<?>>map(c -> {
            c.setStatus(status);
            c.setUpdatedDate(LocalDateTime.now());
            return ResponseEntity.ok(repo.save(c));
        }).orElseGet(() -> ResponseEntity.notFound().build());
    }

    // ── helpers ──────────────────────────────────────────────────────

    private boolean rateLimited(String ip) {
        long now = System.currentTimeMillis();
        Deque<Long> times = recent.computeIfAbsent(ip, k -> new ArrayDeque<>());
        synchronized (times) {
            while (!times.isEmpty() && now - times.peekFirst() > RATE_WINDOW_MS) times.pollFirst();
            if (times.size() >= RATE_MAX) return true;
            times.addLast(now);
        }
        if (recent.size() > 5000) recent.entrySet().removeIf(e -> e.getValue().isEmpty());
        return false;
    }

    // Behind Caddy the real client address is the first entry of X-Forwarded-For.
    private static String clientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) return xff.split(",")[0].trim();
        return request.getRemoteAddr();
    }

    private static ResponseEntity<Map<String, String>> unauthorized() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Session expired. Please sign in again."));
    }

    private static String bearer(String auth) {
        if (auth == null || !auth.startsWith("Bearer ")) return null;
        return auth.substring(7).trim();
    }

    private static String trim(String s) { return s == null ? "" : s.trim(); }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
