package com.mozworld.serviceimpl;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import com.mozworld.entity.IssueEntity;
import com.mozworld.repo.IssueRepository;
import com.mozworld.service.IssueService;
import com.mozworld.service.WhatsAppService;

import jakarta.mail.internet.MimeMessage;

@Service
public class IssueServiceImpl implements IssueService {

    private static final String ID_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a");

    @Autowired
    private IssueRepository issueRepository;

    @Autowired
    private JavaMailSender mailSender;

    @Autowired
    private WhatsAppService whatsAppService;

    @Value("${spring.mail.username:}")
    private String fromEmail;

    @Value("${app.brand.name}")
    private String brandName;

    @Value("${app.brand.phone}")
    private String brandPhone;

    @Value("${app.brand.address}")
    private String brandAddress;

    @Value("${app.frontend.url}")
    private String frontendUrl;

    @Override
    public IssueEntity createIssue(IssueEntity issue) {
        issue.setTrackingId(generateTrackingId());
        issue.setCreatedDate(LocalDateTime.now());

        IssueEntity savedIssue = issueRepository.save(issue);

        whatsAppService.sendIssueNotification(savedIssue);

        if (issue.getEmail() != null && !issue.getEmail().trim().isEmpty()) {
            sendEmailAsync(savedIssue);
        }
        return savedIssue;
    }

    private String generateTrackingId() {
        String id;
        do {
            StringBuilder sb = new StringBuilder("AZM-");
            for (int i = 0; i < 8; i++) {
                sb.append(ID_CHARS.charAt(RANDOM.nextInt(ID_CHARS.length())));
            }
            id = sb.toString();
        } while (issueRepository.findByTrackingId(id).isPresent());
        return id;
    }

    private void sendEmailAsync(IssueEntity issue) {
        if (fromEmail == null || fromEmail.isBlank()) {
            System.out.println("ℹ Email not configured (MAIL_USERNAME empty) — skipping confirmation email");
            return;
        }
        new Thread(() -> sendEmail(issue)).start();
    }

    private void sendEmail(IssueEntity issue) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(fromEmail, brandName);
            helper.setTo(issue.getEmail().trim());
            helper.setSubject("Repair request confirmed – Tracking ID " + issue.getTrackingId() + " | " + brandName);

            String customIssue = (issue.getCustomIssue() != null && !issue.getCustomIssue().trim().isEmpty())
                    ? issue.getCustomIssue().trim()
                    : "—";

            String html = """
                <!DOCTYPE html>
                <html lang="en"><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width, initial-scale=1.0"><title>Repair Confirmation</title></head>
                <body style="margin:0;padding:0;background:#f4f1ea;font-family:'Segoe UI',Arial,sans-serif;">
                  <table align="center" width="100%" cellpadding="0" cellspacing="0" style="max-width:620px;margin:24px auto;background:#ffffff;border-radius:16px;overflow:hidden;box-shadow:0 10px 30px rgba(0,0,0,0.08);">
                    <tr><td align="center" style="background:#0b0b0d;padding:36px 20px;border-bottom:3px solid #d4a73a;">
                      <h1 style="color:#d4a73a;font-size:28px;margin:0;font-weight:700;letter-spacing:1px;">BRAND_PLACEHOLDER</h1>
                      <p style="color:#e8e2d0;font-size:14px;margin:10px 0 0;letter-spacing:3px;">ALL BRANDS · ONE DESTINATION</p>
                    </td></tr>
                    <tr><td style="padding:36px 30px 16px;text-align:center;">
                      <h2 style="font-size:24px;color:#111827;margin:0 0 10px;">Your repair request is confirmed</h2>
                      <p style="font-size:16px;color:#4b5563;margin:0;line-height:1.6;">Hi <strong>NAME_PLACEHOLDER</strong>, thank you for trusting us with your device.</p>
                    </td></tr>
                    <tr><td style="padding:8px 30px 8px;text-align:center;">
                      <div style="display:inline-block;background:#0b0b0d;color:#d4a73a;border-radius:12px;padding:16px 28px;font-size:22px;font-weight:700;letter-spacing:2px;">TRACKING_PLACEHOLDER</div>
                      <p style="font-size:13px;color:#6b7280;margin:10px 0 0;">Keep this ID to track your repair anytime.</p>
                    </td></tr>
                    <tr><td style="padding:24px 30px;">
                      <table width="100%" cellpadding="12" cellspacing="0" style="font-size:15px;border:1px solid #eee5cf;border-radius:12px;">
                        <tr><td style="color:#6b7280;width:40%;">Device</td><td style="color:#111827;font-weight:600;">DEVICE_PLACEHOLDER</td></tr>
                        <tr style="background:#faf7ef;"><td style="color:#6b7280;">Issue</td><td style="color:#111827;font-weight:600;">ISSUE_PLACEHOLDER</td></tr>
                        <tr><td style="color:#6b7280;">Notes</td><td style="color:#111827;">CUSTOM_PLACEHOLDER</td></tr>
                        <tr style="background:#faf7ef;"><td style="color:#6b7280;">Phone</td><td style="color:#111827;">PHONE_PLACEHOLDER</td></tr>
                        <tr><td style="color:#6b7280;">Submitted</td><td style="color:#111827;">DATE_PLACEHOLDER</td></tr>
                      </table>
                    </td></tr>
                    <tr><td style="padding:0 30px 28px;text-align:center;">
                      <p style="font-size:15px;color:#4b5563;line-height:1.7;margin:0 0 18px;">Our technician will call you shortly to confirm the details and share an estimate before any work begins.</p>
                      <a href="TRACK_URL_PLACEHOLDER" style="display:inline-block;background:#d4a73a;color:#0b0b0d;text-decoration:none;font-weight:700;padding:12px 26px;border-radius:999px;">Track my repair</a>
                    </td></tr>
                    <tr><td align="center" style="background:#0b0b0d;padding:24px;color:#a8a29e;font-size:13px;line-height:1.7;">
                      <strong style="color:#d4a73a;">BRAND_PLACEHOLDER</strong><br>ADDRESS_PLACEHOLDER<br>Call / WhatsApp: SHOP_PHONE_PLACEHOLDER
                    </td></tr>
                  </table>
                </body></html>
                """;

            String content = html
                    .replace("BRAND_PLACEHOLDER", escapeHtml(brandName))
                    .replace("NAME_PLACEHOLDER", escapeHtml(issue.getName()))
                    .replace("TRACKING_PLACEHOLDER", escapeHtml(issue.getTrackingId()))
                    .replace("DEVICE_PLACEHOLDER", escapeHtml(issue.getMobileBrand() + " " + issue.getMobileModel()))
                    .replace("ISSUE_PLACEHOLDER", escapeHtml(issue.getIssueType()))
                    .replace("CUSTOM_PLACEHOLDER", escapeHtml(customIssue))
                    .replace("PHONE_PLACEHOLDER", escapeHtml(issue.getPhone()))
                    .replace("DATE_PLACEHOLDER", issue.getCreatedDate().format(DATE_FMT))
                    .replace("TRACK_URL_PLACEHOLDER", escapeHtml(frontendUrl + "/createrequest?track=" + issue.getTrackingId()))
                    .replace("ADDRESS_PLACEHOLDER", escapeHtml(brandAddress))
                    .replace("SHOP_PHONE_PLACEHOLDER", escapeHtml(brandPhone));

            helper.setText(content, true);
            mailSender.send(message);
            System.out.println("✅ Confirmation email sent for " + issue.getTrackingId());
        } catch (Exception e) {
            System.err.println("❌ Email send failed: " + e.getMessage());
        }
    }

    private String escapeHtml(String input) {
        if (input == null) return "";
        return input
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    @Override
    public IssueEntity getIssueByTrackingId(String trackingId) {
        return issueRepository.findByTrackingId(trackingId)
                .orElseThrow(() -> new RuntimeException("Issue not found"));
    }

    @Override
    public List<IssueEntity> getAllIssues() {
        return issueRepository.findAllByOrderByCreatedDateDesc();
    }

    @Override
    public IssueEntity updateStatus(Long id, String status) {
        IssueEntity issue = issueRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Issue not found"));

        boolean changed = !status.equals(issue.getStatus());
        issue.setStatus(status);
        issue.setProgress(progressForStatus(status));
        IssueEntity saved = issueRepository.save(issue);

        if (changed) {
            whatsAppService.sendStatusUpdate(saved.getPhone(), saved.getTrackingId(), status, messageForStatus(status));
        }
        return saved;
    }

    private int progressForStatus(String status) {
        if (status == null) return 0;
        switch (status) {
            case "In Progress": return 40;
            case "In Journey": return 75;
            case "Completed": return 100;
            default: return 0;
        }
    }

    private String messageForStatus(String status) {
        switch (status) {
            case "In Progress": return "Our technician has started working on your device.";
            case "In Journey": return "Your repair is done and your device is on its way back to you / ready for pickup soon.";
            case "Completed": return "Your device is repaired and ready. Thank you for choosing " + brandName + "!";
            default: return "Your request has been received and is waiting for a technician.";
        }
    }
}
