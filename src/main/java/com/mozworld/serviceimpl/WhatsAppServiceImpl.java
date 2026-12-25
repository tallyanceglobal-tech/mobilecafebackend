package com.mozworld.serviceimpl;

import java.util.HashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import com.mozworld.entity.IssueEntity;
import com.mozworld.repo.IssueRepository;
import com.mozworld.service.WhatsAppService;

/**
 * Sends WhatsApp messages through the Meta WhatsApp Cloud API.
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

    @Value("${app.brand.name}")
    private String brandName;

    @Value("${app.brand.phone}")
    private String brandPhone;

    @Value("${app.brand.address}")
    private String brandAddress;

    @Value("${app.frontend.url}")
    private String frontendUrl;

    private boolean isConfigured() {
        return accessToken != null && !accessToken.isBlank()
                && phoneNumberId != null && !phoneNumberId.isBlank();
    }

    @Override
    public void sendIssueNotification(IssueEntity issue) {
        if (!isConfigured()) {
            System.out.println("ℹ WhatsApp not configured — skipping confirmation for " + issue.getTrackingId());
            return;
        }
        new Thread(() -> {
            try {
                sendWhatsAppMessage(formatPhoneNumber(issue.getPhone()), buildIssueNotificationMessage(issue));
                issueRepository.findById(issue.getId()).ifPresent(saved -> {
                    saved.setWhatsappSent("true");
                    issueRepository.save(saved);
                });
                System.out.println("✅ WhatsApp confirmation sent for " + issue.getTrackingId());
            } catch (Exception e) {
                System.err.println("❌ WhatsApp notification failed: " + e.getMessage());
            }
        }).start();
    }

    @Override
    public void sendStatusUpdate(String phoneNumber, String trackingId, String status, String message) {
        if (!isConfigured()) {
            System.out.println("ℹ WhatsApp not configured — skipping status update for " + trackingId);
            return;
        }
        new Thread(() -> {
            try {
                sendWhatsAppMessage(formatPhoneNumber(phoneNumber), buildStatusUpdateMessage(trackingId, status, message));
                System.out.println("✅ WhatsApp status update sent for " + trackingId);
            } catch (Exception e) {
                System.err.println("❌ WhatsApp status update failed: " + e.getMessage());
            }
        }).start();
    }

    private void sendWhatsAppMessage(String phoneNumber, String messageText) throws Exception {
        Map<String, Object> payload = new HashMap<>();
        payload.put("messaging_product", "whatsapp");
        payload.put("to", phoneNumber);
        payload.put("type", "text");
        payload.put("text", Map.of("body", messageText));

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(accessToken);

        HttpEntity<Map<String, Object>> request = new HttpEntity<>(payload, headers);
        String url = String.format("%s/%s/messages", whatsappApiUrl, phoneNumberId);

        ResponseEntity<String> response = restTemplate.postForEntity(url, request, String.class);
        if (!response.getStatusCode().is2xxSuccessful()) {
            throw new RuntimeException("WhatsApp API returned " + response.getStatusCode());
        }
    }

    private String formatPhoneNumber(String phoneNumber) {
        String cleaned = phoneNumber.replaceAll("[^0-9]", "");
        if (cleaned.startsWith("0")) cleaned = cleaned.substring(1);
        if (cleaned.length() == 10) cleaned = "91" + cleaned;
        return cleaned;
    }

    private String buildIssueNotificationMessage(IssueEntity issue) {
        return String.format(
                "✅ *Repair Request Confirmed*\n\n" +
                "Hi %s,\n\n" +
                "Thank you for choosing *%s*.\n\n" +
                "*Tracking ID:* %s\n" +
                "📱 Device: %s %s\n" +
                "🔧 Issue: %s\n\n" +
                "Our technician will call you shortly with an estimate before any work begins.\n\n" +
                "Track anytime: %s/createrequest?track=%s\n\n" +
                "🏪 %s\n📍 %s\n📞 %s",
                issue.getName(), brandName, issue.getTrackingId(),
                issue.getMobileBrand(), issue.getMobileModel(), issue.getIssueType(),
                frontendUrl, issue.getTrackingId(),
                brandName, brandAddress, brandPhone
        );
    }

    private String buildStatusUpdateMessage(String trackingId, String status, String additionalMessage) {
        return String.format(
                "📱 *Repair Update – %s*\n\n" +
                "Status: *%s*\n%s\n\n" +
                "Track: %s/createrequest?track=%s\n\n" +
                "🏪 %s · 📞 %s",
                trackingId, status, additionalMessage, frontendUrl, trackingId, brandName, brandPhone
        );
    }
}
