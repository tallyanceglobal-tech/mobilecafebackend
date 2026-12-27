package com.mozworld.serviceimpl;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mozworld.entity.IssueEntity;
import com.mozworld.service.SheetSyncService;

import jakarta.annotation.PreDestroy;

/**
 * Sends repair requests to a Google Apps Script web app bound to the shop's Google Sheet
 * (script: deploy/google-sheet/AppsScript.gs). The script adds a row for a new tracking ID
 * or updates the existing row.
 *
 * Off unless GOOGLE_SHEET_WEBHOOK_URL and GOOGLE_SHEET_SECRET are set. A sheet outage never
 * affects the customer: calls run on a background thread and failures are only logged.
 */
@Service
public class GoogleSheetSyncServiceImpl implements SheetSyncService {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter SHEET_FMT = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a", Locale.ENGLISH);
    private static final int BATCH = 100;
    private static final long[] RETRY_WAIT_MS = { 0, 3000, 10000 };

    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    // One worker keeps updates in order: a request's "created" row is written before its status changes.
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "sheet-sync");
        t.setDaemon(true);
        return t;
    });

    @Value("${app.sheet.webhook-url:}")
    private String webhookUrl;

    @Value("${app.sheet.secret:}")
    private String secret;

    @Override
    public boolean isConfigured() {
        boolean urlOk = webhookUrl != null && (webhookUrl.startsWith("https://")
                || webhookUrl.startsWith("http://localhost") || webhookUrl.startsWith("http://127.0.0.1"));
        return urlOk && secret != null && !secret.isBlank();
    }

    @Override
    public void upsertAsync(IssueEntity issue) {
        if (!isConfigured() || issue == null) return;
        Map<String, Object> row = toRow(issue);
        worker.submit(() -> {
            for (int attempt = 0; attempt < RETRY_WAIT_MS.length; attempt++) {
                try {
                    if (RETRY_WAIT_MS[attempt] > 0) Thread.sleep(RETRY_WAIT_MS[attempt]);
                    send(List.of(row));
                    System.out.println("✅ Google Sheet updated for " + row.get("trackingId"));
                    return;
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (Exception e) {
                    System.err.println("⚠ Google Sheet update failed for " + row.get("trackingId")
                            + " (attempt " + (attempt + 1) + "): " + e.getMessage());
                }
            }
        });
    }

    @Override
    public int syncAll(List<IssueEntity> issues) throws Exception {
        if (!isConfigured()) throw new IllegalStateException("not-configured");
        int done = 0;
        List<Map<String, Object>> rows = new ArrayList<>();
        // Oldest first, so a brand-new sheet lists requests in the order they came in.
        for (int i = issues.size() - 1; i >= 0; i--) rows.add(toRow(issues.get(i)));
        for (int from = 0; from < rows.size(); from += BATCH) {
            done += send(rows.subList(from, Math.min(rows.size(), from + BATCH)));
        }
        return done;
    }

    private int send(List<Map<String, Object>> rows) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("secret", secret);
        payload.put("action", "upsert");
        payload.put("rows", rows);

        HttpRequest req = HttpRequest.newBuilder(URI.create(webhookUrl))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload)))
                .build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());

        JsonNode body;
        try {
            body = json.readTree(res.body());
        } catch (Exception e) {
            throw new IllegalStateException("HTTP " + res.statusCode() + ", not a script reply (check the web app URL and that access is 'Anyone')");
        }
        if (body == null || !body.path("ok").asBoolean(false)) {
            String err = body == null ? "empty reply" : body.path("error").asText("unknown error");
            throw new IllegalStateException("script said: " + err);
        }
        return body.path("count").asInt(rows.size());
    }

    private static Map<String, Object> toRow(IssueEntity i) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("trackingId", nz(i.getTrackingId()));
        r.put("submitted", fmt(i.getCreatedDate()));
        r.put("name", nz(i.getName()));
        r.put("phone", nz(i.getPhone()));
        r.put("email", nz(i.getEmail()));
        r.put("address", nz(i.getAddress()));
        r.put("brand", nz(i.getMobileBrand()));
        r.put("model", nz(i.getMobileModel()));
        r.put("problem", nz(i.getIssueType()));
        r.put("notes", nz(i.getCustomIssue()));
        r.put("status", nz(i.getStatus()));
        r.put("progress", i.getProgress());
        r.put("lastUpdated", fmt(i.getUpdatedDate() != null ? i.getUpdatedDate() : i.getCreatedDate()));
        r.put("completedOn", fmt(i.getCompletedDate()));
        r.put("rating", i.getRating() == null ? "" : i.getRating());
        r.put("review", nz(i.getFeedback()));
        return r;
    }

    // Stored times are the server's local time; the sheet always shows India time.
    private static String fmt(LocalDateTime t) {
        if (t == null) return "";
        return t.atZone(ZoneId.systemDefault()).withZoneSameInstant(IST).format(SHEET_FMT);
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    @PreDestroy
    void shutdown() {
        worker.shutdown();
    }
}
