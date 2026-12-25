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

@RestController
@RequestMapping("/api/issues")
public class IssueController {

    private static final Set<String> STATUSES = Set.of("Pending", "In Progress", "In Journey", "Completed");

    @Autowired
    private IssueService issueService;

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
        IssueEntity saved = issueService.createIssue(issue);
        return ResponseEntity.ok(Map.of("trackingId", saved.getTrackingId()));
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
            return ResponseEntity.ok(body);
        } catch (RuntimeException e) {
            return ResponseEntity.notFound().build();
        }
    }

    // ── Portal (staff only, needs X-Portal-Key header) ───────────────

    @PostMapping("/portal/login")
    public ResponseEntity<?> portalLogin(@RequestBody Map<String, String> body) {
        if (!isPortalKey(body.get("password"))) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Wrong password"));
        }
        return ResponseEntity.ok(Map.of("ok", true));
    }

    @GetMapping
    public ResponseEntity<?> getAllIssues(@RequestHeader(value = "X-Portal-Key", required = false) String key) {
        if (!isPortalKey(key)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Unauthorized"));
        }
        List<IssueEntity> all = issueService.getAllIssues();
        return ResponseEntity.ok(all);
    }

    @PutMapping("/{id}/status")
    public ResponseEntity<?> updateStatus(@PathVariable Long id,
                                          @RequestBody Map<String, String> body,
                                          @RequestHeader(value = "X-Portal-Key", required = false) String key) {
        if (!isPortalKey(key)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Unauthorized"));
        }
        String status = body.get("status");
        if (status == null || !STATUSES.contains(status)) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid status"));
        }
        try {
            IssueEntity updated = issueService.updateStatus(id, status);
            return ResponseEntity.ok(updated);
        } catch (RuntimeException e) {
            return ResponseEntity.notFound().build();
        }
    }

    // ── helpers ──────────────────────────────────────────────────────

    private boolean isPortalKey(String key) {
        if (key == null || portalPassword == null || portalPassword.isEmpty()) return false;
        return MessageDigest.isEqual(
                key.getBytes(StandardCharsets.UTF_8),
                portalPassword.getBytes(StandardCharsets.UTF_8));
    }

    private static String firstName(String name) {
        if (name == null || name.isBlank()) return "";
        return name.trim().split("\\s+")[0];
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
