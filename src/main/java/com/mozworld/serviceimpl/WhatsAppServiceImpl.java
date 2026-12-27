package com.mozworld.serviceimpl;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;

import com.mozworld.entity.IssueEntity;
import com.mozworld.repo.IssueRepository;
import com.mozworld.service.WhatsAppService;

/**
 * Sends WhatsApp messages through the Meta WhatsApp Cloud API.
 *
 * Meta only delivers business-started messages that use an approved template, so set
 * WHATSAPP_TEMPLATE_CONFIRMATION and WHATSAPP_TEMPLATE_STATUS (see README, "Automatic WhatsApp").
 * Without a template name the message goes as plain text, which Meta only delivers to customers
 * who messaged the shop in the last 24 hours.
 * If WHATSAPP_TOKEN / WHATSAPP_PHONE_ID are not configured, messages are skipped.
 */
@Service
public class WhatsAppServiceImpl implements WhatsAppService {

    @Autowired
    private RestTemplate restTemplate;

    @Autowired
    private IssueRepository issueRepository;

    @Value("${whatsapp.api.url}")
    private String whatsappApiUrl;

    @Value("${whatsapp.phone.number.id:}")
    private String phoneNumberId;

    @Value("${whatsapp.access.token:}")
    private String accessToken;

    // Approved template names (Meta Business Manager → WhatsApp Manager → Message templates)
    @Value("${whatsapp.template.confirmation:}")
    private String confirmationTemplate;

    @Value("${whatsapp.template.status:}")
    private String statusTemplate;

    @Value("${whatsapp.template.language:en}")
    private String templateLanguage;

    @Value("${app.brand.name}")
    private String brandName;

    @Value("${app.brand.phone}")
    private String brandPhone;

    @Value("${app.brand.address}")
    private String brandAddress;

    @Value("${app.frontend.url}")
    private String frontendUrl;

    private boolean isConfigured() {
        return notBlank(accessToken) && notBlank(phoneNumberId);
    }

    @Override
    public void sendIssueNotification(IssueEntity issue) {
        if (!isConfigured()) {
            System.out.println("ℹ WhatsApp not configured — skipping confirmation for " + issue.getTrackingId());
            return;
        }
        new Thread(() -> {
            try {
                String to = formatPhoneNumber(issue.getPhone());
                if (notBlank(confirmationTemplate)) {
                    // Template body: Hi {{1}}, ... Tracking ID: {{2}} ... Device: {{3}} ... Track: {{4}}
                    sendTemplate(to, confirmationTemplate, List.of(
                            firstName(issue.getName()), issue.getTrackingId(), device(issue), trackUrl(issue.getTrackingId())));
                } else {
                    sendText(to, buildIssueNotificationMessage(issue));
                }
                issueRepository.findById(issue.getId()).ifPresent(saved -> {
                    saved.setWhatsappSent("true");
                    issueRepository.save(saved);
                });
                System.out.println("✅ WhatsApp confirmation sent for " + issue.getTrackingId());
            } catch (Exception e) {
                System.err.println("❌ WhatsApp confirmation failed for " + issue.getTrackingId() + ": " + describe(e));
            }
        }).start();
    }

    @Override
    public void sendStatusUpdate(IssueEntity issue, String message) {
        if (!isConfigured()) {
            System.out.println("ℹ WhatsApp not configured — skipping status update for " + issue.getTrackingId());
            return;
        }
        new Thread(() -> {
            try {
                String to = formatPhoneNumber(issue.getPhone());
                if (notBlank(statusTemplate)) {
                    // Template body: Hi {{1}}, update on repair {{2}}: {{3}}. {{4}} Track: {{5}}
                    sendTemplate(to, statusTemplate, List.of(
                            firstName(issue.getName()), issue.getTrackingId(), statusLabel(issue.getStatus()),
                            message, trackUrl(issue.getTrackingId())));
                } else {
                    sendText(to, buildStatusUpdateMessage(issue, message));
                }
                System.out.println("✅ WhatsApp status update sent for " + issue.getTrackingId());
            } catch (Exception e) {
                System.err.println("❌ WhatsApp status update failed for " + issue.getTrackingId() + ": " + describe(e));
            }
        }).start();
    }

    private void sendTemplate(String to, String template, List<String> params) {
        List<Map<String, String>> parameters = new ArrayList<>();
        for (String p : params) parameters.add(Map.of("type", "text", "text", cleanParam(p)));

        Map<String, Object> payload = new HashMap<>();
        payload.put("messaging_product", "whatsapp");
        payload.put("to", to);
        payload.put("type", "template");
        payload.put("template", Map.of(
                "name", template,
                "language", Map.of("code", templateLanguage),
                "components", List.of(Map.of("type", "body", "parameters", parameters))));
        post(payload);
    }

    private void sendText(String to, String messageText) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("messaging_product", "whatsapp");
        payload.put("to", to);
        payload.put("type", "text");
        payload.put("text", Map.of("body", messageText));
        post(payload);
    }

    private void post(Map<String, Object> payload) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(accessToken);

        String url = String.format("%s/%s/messages", whatsappApiUrl.replaceAll("/+$", ""), phoneNumberId);
        ResponseEntity<String> response = restTemplate.postForEntity(url, new HttpEntity<>(payload, headers), String.class);
        if (!response.getStatusCode().is2xxSuccessful()) {
            throw new RuntimeException("WhatsApp API returned " + response.getStatusCode());
        }
    }

    // Meta rejects template parameters that are empty or contain new lines, tabs or 4+ spaces in a row.
    private static String cleanParam(String s) {
        String v = s == null ? "" : s.replaceAll("[\\r\\n\\t]+", " ").replaceAll(" {2,}", " ").trim();
        return v.isEmpty() ? "-" : v;
    }

    private static String describe(Exception e) {
        if (e instanceof RestClientResponseException r) {
            return r.getStatusCode() + " " + r.getResponseBodyAsString();
        }
        return e.getMessage();
    }

    private String formatPhoneNumber(String phoneNumber) {
        String cleaned = phoneNumber.replaceAll("[^0-9]", "");
        if (cleaned.startsWith("0")) cleaned = cleaned.substring(1);
        if (cleaned.length() == 10) cleaned = "91" + cleaned;
        return cleaned;
    }

    private String trackUrl(String trackingId) {
        return frontendUrl.replaceAll("/+$", "") + "/createrequest?track=" + trackingId;
    }

    private static String device(IssueEntity issue) {
        String d = (nz(issue.getMobileBrand()) + " " + nz(issue.getMobileModel())).trim();
        return d.isEmpty() ? "your device" : d;
    }

    private static String statusLabel(String status) {
        if (status == null) return "Received";
        switch (status) {
            case "In Progress": return "Repair in progress";
            case "In Journey": return "Final quality checks";
            case "Completed": return "Ready for pickup";
            default: return "Received";
        }
    }

    private static String firstName(String name) {
        if (name == null || name.isBlank()) return "there";
        return name.trim().split("\\s+")[0];
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    private String buildIssueNotificationMessage(IssueEntity issue) {
        return String.format(
                "✅ *Repair Request Confirmed*\n\n" +
                "Hi %s,\n\n" +
                "Thank you for choosing *%s*.\n\n" +
                "*Tracking ID:* %s\n" +
                "📱 Device: %s\n" +
                "🔧 Issue: %s\n\n" +
                "Our technician will call you shortly with an estimate before any work begins.\n\n" +
                "Track anytime: %s\n\n" +
                "🏪 %s\n📍 %s\n📞 %s",
                firstName(issue.getName()), brandName, issue.getTrackingId(),
                device(issue), nz(issue.getIssueType()),
                trackUrl(issue.getTrackingId()),
                brandName, brandAddress, brandPhone
        );
    }

    private String buildStatusUpdateMessage(IssueEntity issue, String additionalMessage) {
        return String.format(
                "📱 *Repair Update – %s*\n\n" +
                "Hi %s,\n" +
                "Status: *%s*\n%s\n\n" +
                "Track: %s\n\n" +
                "🏪 %s · 📞 %s",
                issue.getTrackingId(), firstName(issue.getName()), statusLabel(issue.getStatus()), additionalMessage,
                trackUrl(issue.getTrackingId()), brandName, brandPhone
        );
    }
}
