package com.mozworld.controller;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.mozworld.entity.IssueEntity;
import com.mozworld.service.IssueService;
import com.mozworld.service.PortalSessionService;
import com.mozworld.service.SheetSyncService;

@RestController
@RequestMapping("/api/issues")
public class IssueController {

    private static final Set<String> STATUSES = Set.of("Pending", "In Progress", "In Journey", "Completed");

    @Autowired
    private IssueService issueService;

    @Autowired
    private PortalSessionService sessions;

    @Autowired
    private SheetSyncService sheetSync;

    @Value("${app.portal.password}")
    private String portalPassword;

    // ── Public: customer creates a repair request ────────────────────
    @PostMapping
    public ResponseEntity<Map<String, String>> createIssue(@RequestBody IssueEntity issue) {
        String error = validate(issue);
        if (error != null) {
            return ResponseEntity.badRequest().body(Map.of("error", error));
        }
        issue.setId(null);
        issue.setStatus("Pending");
        issue.setProgress(0);
        issue.setRating(null);
        issue.setFeedback(null);
        issue.setFeedbackDate(null);
        issue.setFeedbackPublished(null);
        issue.setUpdatedDate(null);
        issue.setCompletedDate(null);
        issue.setWhatsappSent("false");
        IssueEntity saved = issueService.createIssue(issue);
        return ResponseEntity.ok(Map.of("trackingId", saved.getTrackingId()));
    }

    // ── Public: testimonials for the home page ───────────────────────
    @GetMapping("/testimonials")
    public List<Map<String, Object>> testimonials() {
        return issueService.getTestimonials().stream().map(i -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", displayName(i.getName()));
            m.put("rating", i.getRating());
            m.put("comment", i.getFeedback());
            m.put("device", ((nz(i.getMobileBrand()) + " " + nz(i.getMobileModel())).trim()));
            m.put("date", i.getFeedbackDate());
            return m;
        }).toList();
    }

    // ── Public: customer tracks a request (no personal details returned) ──
    @GetMapping("/{trackingId}")
    public ResponseEntity<?> getIssue(@PathVariable String trackingId) {
        try {
            IssueEntity issue = issueService.getIssueByTrackingId(trackingId.trim().toUpperCase());
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("trackingId", issue.getTrackingId());
            body.put("name", firstName(issue.getName()));
            body.put("mobileBrand", issue.getMobileBrand());
            body.put("mobileModel", issue.getMobileModel());
            body.put("issueType", issue.getIssueType());
            body.put("status", issue.getStatus());
            body.put("progress", issue.getProgress());
            body.put("createdDate", issue.getCreatedDate());
            body.put("rating", issue.getRating());
            return ResponseEntity.ok(body);
        } catch (RuntimeException e) {
            return ResponseEntity.notFound().build();
        }
    }

    // ── Public: customer rates a completed repair ────────────────────
    @PostMapping("/{trackingId}/feedback")
    public ResponseEntity<?> feedback(@PathVariable String trackingId, @RequestBody Map<String, Object> body) {
        int rating;
        try {
            rating = Integer.parseInt(String.valueOf(body.get("rating")));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Choose a rating from 1 to 5"));
        }
        if (rating < 1 || rating > 5) {
            return ResponseEntity.badRequest().body(Map.of("error", "Choose a rating from 1 to 5"));
        }
        String comment = body.get("comment") == null ? null : String.valueOf(body.get("comment"));
        if (comment != null && comment.length() > 500) {
            return ResponseEntity.badRequest().body(Map.of("error", "Comment is too long (max 500 characters)"));
        }
        try {
            IssueEntity saved = issueService.submitFeedback(trackingId.trim().toUpperCase(), rating, comment);
            return ResponseEntity.ok(Map.of("ok", true, "rating", saved.getRating()));
        } catch (IllegalStateException e) {
            String msg = "already-rated".equals(e.getMessage())
                    ? "You have already rated this repair. Thank you!"
                    : "You can rate once the repair is completed.";
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", msg));
        } catch (RuntimeException e) {
            return ResponseEntity.notFound().build();
        }
    }

    // ── Portal (staff only) ──────────────────────────────────────────

    @PostMapping("/portal/login")
    public ResponseEntity<?> portalLogin(@RequestBody Map<String, String> body) {
        if (!passwordMatches(body.get("password"))) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Wrong password"));
        }
        var s = sessions.create();
        return ResponseEntity.ok(Map.of(
                "token", s.getKey(),
                "sessionId", s.getValue().sessionId(),
                "expiresAt", s.getValue().expiresAt().toString()));
    }

    @PostMapping("/portal/logout")
    public ResponseEntity<?> portalLogout(@RequestHeader(value = "Authorization", required = false) String auth) {
        sessions.revoke(bearer(auth));
        return ResponseEntity.ok(Map.of("ok", true));
    }

    @GetMapping
    public ResponseEntity<?> getAllIssues(@RequestHeader(value = "Authorization", required = false) String auth) {
        if (!sessions.isValid(bearer(auth))) return unauthorized();
        return ResponseEntity.ok(issueService.getAllIssues());
    }

    @PutMapping("/{id}/status")
    public ResponseEntity<?> updateStatus(@PathVariable Long id,
                                          @RequestBody Map<String, String> body,
                                          @RequestHeader(value = "Authorization", required = false) String auth) {
        if (!sessions.isValid(bearer(auth))) return unauthorized();
        String status = body.get("status");
        if (status == null || !STATUSES.contains(status)) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid status"));
        }
        try {
            return ResponseEntity.ok(issueService.updateStatus(id, status));
        } catch (RuntimeException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @PutMapping("/{id}/feedback-visibility")
    public ResponseEntity<?> feedbackVisibility(@PathVariable Long id,
                                                @RequestBody Map<String, Boolean> body,
                                                @RequestHeader(value = "Authorization", required = false) String auth) {
        if (!sessions.isValid(bearer(auth))) return unauthorized();
        try {
            return ResponseEntity.ok(issueService.setFeedbackPublished(id, Boolean.TRUE.equals(body.get("published"))));
        } catch (RuntimeException e) {
            return ResponseEntity.notFound().build();
        }
    }

    // Sends every request to the Google Sheet (first-time fill, or to repair a sheet that was edited by hand).
    @PostMapping("/portal/sheet-sync")
    public ResponseEntity<?> sheetSync(@RequestHeader(value = "Authorization", required = false) String auth) {
        if (!sessions.isValid(bearer(auth))) return unauthorized();
        if (!sheetSync.isConfigured()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("error", "Google Sheet is not connected yet."));
        }
        try {
            int count = sheetSync.syncAll(issueService.getAllIssues());
            return ResponseEntity.ok(Map.of("ok", true, "count", count));
        } catch (Exception e) {
            System.err.println("⚠ Google Sheet full sync failed: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(Map.of("error", "Google Sheet did not accept the update. Please try again."));
        }
    }

    // ── helpers ──────────────────────────────────────────────────────

    private static ResponseEntity<Map<String, String>> unauthorized() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Session expired. Please sign in again."));
    }

    private static String bearer(String auth) {
        if (auth == null || !auth.startsWith("Bearer ")) return null;
        return auth.substring(7).trim();
    }

    private boolean passwordMatches(String key) {
        if (key == null || portalPassword == null || portalPassword.isEmpty()) return false;
        return MessageDigest.isEqual(key.getBytes(StandardCharsets.UTF_8), portalPassword.getBytes(StandardCharsets.UTF_8));
    }

    private static String nz(String s) { return s == null ? "" : s; }

    private static String firstName(String name) {
        if (name == null || name.isBlank()) return "";
        return name.trim().split("\\s+")[0];
    }

    // "Rahul Verma" -> "Rahul V."
    private static String displayName(String name) {
        if (name == null || name.isBlank()) return "Customer";
        String[] parts = name.trim().split("\\s+");
        return parts.length > 1 ? parts[0] + " " + Character.toUpperCase(parts[parts.length - 1].charAt(0)) + "." : parts[0];
    }

    private static boolean blank(String s) {
        return s == null || s.trim().isEmpty();
    }

    private static String validate(IssueEntity i) {
        if (i == null) return "Request body missing";
        if (blank(i.getName())) return "Name is required";
        if (blank(i.getPhone())) return "Phone is required";
        String digits = i.getPhone().replaceAll("[^0-9]", "");
        if (digits.length() < 10 || digits.length() > 12) return "Enter a valid 10-digit phone number";
        if (blank(i.getMobileBrand())) return "Brand is required";
        if (blank(i.getMobileModel())) return "Model is required";
        if (blank(i.getIssueType())) return "Issue type is required";
        if (!blank(i.getEmail()) && !i.getEmail().trim().matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            return "Enter a valid email address";
        }
        if (i.getName().length() > 120 || (i.getAddress() != null && i.getAddress().length() > 255)
                || (i.getCustomIssue() != null && i.getCustomIssue().length() > 255)) {
            return "Some fields are too long";
        }
        return null;
    }
}
