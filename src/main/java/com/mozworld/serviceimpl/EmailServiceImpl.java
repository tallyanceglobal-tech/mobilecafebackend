package com.mozworld.serviceimpl;

import java.time.Year;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import com.mozworld.entity.ContactEntity;
import com.mozworld.entity.IssueEntity;
import com.mozworld.service.EmailService;

import jakarta.mail.internet.MimeMessage;

/**
 * Branded HTML emails: booking confirmation, every status change, and a staff
 * alert for each Contact page message.
 * The logo is embedded (cid:logo) so it shows even before the website is public.
 * If MAIL_USERNAME is empty, emails are skipped.
 */
@Service
public class EmailServiceImpl implements EmailService {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a");
    private static final List<String> STAGES = List.of("Pending", "In Progress", "In Journey", "Completed");
    private static final List<String> STAGE_LABELS = List.of("Received", "Repairing", "Final checks", "Ready");

    private static final String GOLD = "#C9A13B";
    private static final String INK = "#0B0B0D";

    @Autowired
    private JavaMailSender mailSender;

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

    // Inbox that receives a copy of every Contact page message
    @Value("${app.contact.notify-email:tallyanceglobal@gmail.com}")
    private String contactNotifyEmail;

    // Developer option: also save each email as an HTML file here (leave empty in production)
    @Value("${MAIL_PREVIEW_DIR:}")
    private String previewDir;

    // ── public API ───────────────────────────────────────────────────

    @Override
    public void sendConfirmation(IssueEntity issue) {
        if (!canSend(issue)) return;
        String first = firstName(issue.getName());
        String body = """
            <h1 style="margin:0 0 8px;font-size:24px;line-height:1.3;color:#111111;font-weight:700;">Your repair request is confirmed</h1>
            <p style="margin:0 0 24px;font-size:15px;line-height:1.7;color:#4b4b4b;">Hi %s, thank you for choosing %s. We have received your request and a technician will call you shortly to confirm the details and share an estimate before any work begins.</p>
            %s
            %s
            %s
            %s
            """.formatted(
                esc(first), esc(brandName),
                trackingCard(issue),
                stageTracker(issue.getStatus()),
                detailsTable(issue),
                button("Track my repair", trackUrl(issue)));
        send(issue, "Repair confirmed · " + issue.getTrackingId() + " · " + brandName,
             "Your tracking ID is " + issue.getTrackingId() + ". Save it to follow your repair.", body);
    }

    @Override
    public void sendStatusUpdate(IssueEntity issue) {
        if (!canSend(issue)) return;
        String status = issue.getStatus() == null ? "Pending" : issue.getStatus();
        String first = firstName(issue.getName());
        boolean done = "Completed".equals(status);
        String headline = switch (status) {
            case "In Progress" -> "Your device is being repaired";
            case "In Journey" -> "Repair done · final checks";
            case "Completed" -> "Your device is ready!";
            default -> "We have your request";
        };
        String template = switch (status) {
            case "In Progress" -> "Good news, %s. A technician has started working on your %s.";
            case "In Journey" -> "%s, the repair on your %s is complete. We are running final quality checks and getting it ready for you.";
            case "Completed" -> "%s, your %s is repaired and ready. Thank you for trusting us with it.";
            default -> "%s, your request for your %s is in our queue and will be picked up shortly.";
        };
        String message = template.formatted(esc(first), esc(device(issue)));

        String rateBlock = done ? """
            <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="margin:8px 0 24px;background:#FBF6E9;border:1px solid #EFE2BF;border-radius:14px;">
              <tr><td style="padding:20px 22px;text-align:center;">
                <p style="margin:0 0 6px;font-size:22px;letter-spacing:4px;color:%s;">&#9733;&#9733;&#9733;&#9733;&#9733;</p>
                <p style="margin:0 0 4px;font-size:15px;font-weight:700;color:#111111;">How did we do?</p>
                <p style="margin:0 0 14px;font-size:13px;color:#6b6b6b;">Your rating takes 10 seconds and helps other customers choose with confidence.</p>
                <a href="%s" style="display:inline-block;background:%s;color:#ffffff;text-decoration:none;font-size:13px;font-weight:700;padding:10px 22px;border-radius:999px;">Rate your experience</a>
              </td></tr>
            </table>
            """.formatted(GOLD, esc(trackUrl(issue)), INK) : "";

        String body = """
            <p style="margin:0 0 10px;"><span style="display:inline-block;background:%s;color:%s;font-size:11px;font-weight:700;letter-spacing:1.5px;text-transform:uppercase;padding:6px 12px;border-radius:999px;">%s · %d%%</span></p>
            <h1 style="margin:0 0 8px;font-size:24px;line-height:1.3;color:#111111;font-weight:700;">%s</h1>
            <p style="margin:0 0 24px;font-size:15px;line-height:1.7;color:#4b4b4b;">%s</p>
            %s
            %s
            %s
            %s
            """.formatted(
                done ? "#E7F6EC" : "#FBF6E9", done ? "#1E7B45" : "#8A6A1F", esc(status), issue.getProgress(),
                headline, message,
                stageTracker(status),
                rateBlock,
                trackingCard(issue),
                button(done ? "View repair details" : "Track my repair", trackUrl(issue)));
        send(issue, "Repair update: " + status + " · " + issue.getTrackingId() + " · " + brandName,
             headline + " – tracking ID " + issue.getTrackingId() + ".", body);
    }

    @Override
    public void sendContactNotification(ContactEntity c) {
        if (blank(fromEmail)) {
            System.out.println("ℹ Email not configured — skipping contact notification #" + c.getId());
            return;
        }
        String notifyTo = blank(contactNotifyEmail) ? "tallyanceglobal@gmail.com" : contactNotifyEmail.trim();
        String base = frontendUrl.replaceAll("/+$", "");
        String received = c.getCreatedDate() == null ? "—" : c.getCreatedDate().format(DATE_FMT);
        String phone = c.getPhone() == null ? "" : c.getPhone();
        String phoneFmt = phone.length() == 10 ? "+91 " + phone.substring(0, 5) + " " + phone.substring(5) : phone;

        String[][] rows = {
            {"Name", c.getName()},
            {"Phone", phoneFmt},
            {"Email", blank(c.getEmail()) ? "—" : c.getEmail()},
            {"Topic", c.getTopic()},
            {"Received", received},
        };
        StringBuilder table = new StringBuilder();
        for (int i = 0; i < rows.length; i++) {
            String line = i > 0 ? "border-top:1px solid #F1EDE3;" : "";
            table.append("""
                <tr><td style="padding:9px 14px;font-size:12px;color:#8a8a8a;width:30%%;%s">%s</td>
                    <td style="padding:9px 14px;font-size:13.5px;color:#111111;font-weight:600;%s">%s</td></tr>
                """.formatted(line, rows[i][0], line, esc(rows[i][1])));
        }

        String waText = "Hi " + firstName(c.getName()) + ", this is " + brandName + " replying to your message.";
        StringBuilder buttons = new StringBuilder();
        buttons.append(pill("Call", "tel:+91" + phone, INK, "#ffffff"));
        buttons.append(pill("WhatsApp", "https://wa.me/91" + phone + "?text=" + java.net.URLEncoder.encode(waText, java.nio.charset.StandardCharsets.UTF_8), "#25D366", "#ffffff"));
        if (!blank(c.getEmail())) {
            String subject = "Re: your message to " + brandName;
            buttons.append(pill("Reply by email", "mailto:" + c.getEmail().trim() + "?subject=" + java.net.URLEncoder.encode(subject, java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20"), "#ffffff", INK));
        }
        buttons.append(pill("Open portal", base + "/portalmanagement", GOLD, INK));

        String html = """
            <!DOCTYPE html>
            <html lang="en"><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="color-scheme" content="light"><title>New contact request</title></head>
            <body style="margin:0;padding:0;background:#F3EFE6;font-family:'Segoe UI',Roboto,Helvetica,Arial,sans-serif;">
              <div style="display:none;max-height:0;overflow:hidden;opacity:0;">%s · %s</div>
              <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="background:#F3EFE6;">
                <tr><td align="center" style="padding:22px 12px;">
                  <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="max-width:560px;background:#ffffff;border-radius:16px;overflow:hidden;box-shadow:0 10px 30px rgba(11,11,13,0.08);">
                    <tr><td style="background:%s;padding:14px 20px;border-bottom:3px solid %s;">
                      <table role="presentation" width="100%%" cellpadding="0" cellspacing="0"><tr>
                        <td width="44" style="vertical-align:middle;"><img src="cid:logo" width="40" height="40" alt="" style="display:block;width:40px;height:40px;border-radius:50%%;border:1.5px solid %s;"></td>
                        <td style="vertical-align:middle;padding-left:12px;">
                          <p style="margin:0;font-family:Georgia,'Times New Roman',serif;font-size:17px;font-weight:700;color:#ffffff;">%s</p>
                          <p style="margin:2px 0 0;font-size:10px;letter-spacing:2px;color:%s;">WEBSITE · CONTACT REQUEST</p>
                        </td>
                        <td align="right" style="vertical-align:middle;"><span style="display:inline-block;background:%s;color:%s;font-size:10.5px;font-weight:700;letter-spacing:1px;padding:5px 10px;border-radius:999px;">NEW</span></td>
                      </tr></table>
                    </td></tr>
                    <tr><td style="padding:22px 22px 6px;">
                      <p style="margin:0 0 4px;font-size:12px;color:#8a8a8a;">%s</p>
                      <h1 style="margin:0 0 14px;font-size:19px;line-height:1.35;color:#111111;font-weight:700;">%s sent a message</h1>
                      <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="margin:0 0 16px;background:#FBF8F0;border-left:3px solid %s;border-radius:8px;">
                        <tr><td style="padding:13px 15px;font-size:14px;line-height:1.65;color:#2b2b2b;white-space:pre-wrap;">%s</td></tr>
                      </table>
                      <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="margin:0 0 18px;border:1px solid #EEE9DD;border-radius:10px;border-collapse:separate;">%s</table>
                      <p style="margin:0 0 18px;text-align:center;">%s</p>
                    </td></tr>
                    <tr><td style="background:#FAF7F0;padding:12px 22px;border-top:1px solid #F1EDE3;">
                      <p style="margin:0;font-size:11.5px;line-height:1.6;color:#8a8a8a;text-align:center;">Sent from the Contact page of <a href="%s" style="color:#8A6A1F;text-decoration:none;">%s</a>. Mark it Contacted in the portal once you reply.</p>
                    </td></tr>
                  </table>
                </td></tr>
              </table>
            </body></html>
            """.formatted(
                esc(c.getTopic()), esc(c.getName()),
                INK, GOLD, GOLD, esc(brandName), GOLD, GOLD, INK,
                esc(received + " · " + c.getTopic()), esc(c.getName()),
                GOLD, esc(c.getMessage()),
                table, buttons,
                esc(base), esc(base.replaceFirst("^https?://", "")));

        String subject = "New contact request · " + c.getName() + " · " + c.getTopic();
        String replyTo = blank(c.getEmail()) ? null : c.getEmail().trim();
        deliver(notifyTo, replyTo, subject, html, "contact_" + c.getId() + ".html", "contact #" + c.getId());
    }

    private static String pill(String label, String href, String bg, String fg) {
        String border = "#ffffff".equals(bg) ? "border:1px solid #D9D2C0;" : "";
        return """
            <a href="%s" style="display:inline-block;margin:4px 3px;padding:9px 16px;background:%s;color:%s;%sfont-size:13px;font-weight:700;text-decoration:none;border-radius:999px;">%s</a>"""
            .formatted(esc(href), bg, fg, border, esc(label));
    }

    // ── building blocks ──────────────────────────────────────────────

    private String trackingCard(IssueEntity issue) {
        return """
            <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="margin:0 0 24px;background:%s;border-radius:14px;">
              <tr><td style="padding:20px 22px;">
                <p style="margin:0;font-size:11px;letter-spacing:2px;text-transform:uppercase;color:#bfb49a;">Tracking ID</p>
                <p style="margin:6px 0 0;font-family:'Courier New',monospace;font-size:24px;font-weight:700;letter-spacing:2px;color:%s;">%s</p>
                <p style="margin:6px 0 0;font-size:13px;color:#d9d4c7;">%s · %s</p>
              </td></tr>
            </table>
            """.formatted(INK, GOLD, esc(issue.getTrackingId()), esc(device(issue)), esc(issue.getIssueType()));
    }

    private String stageTracker(String status) {
        int current = Math.max(0, STAGES.indexOf(status == null ? "Pending" : status));
        boolean allDone = "Completed".equals(status);
        StringBuilder cells = new StringBuilder();
        for (int i = 0; i < STAGES.size(); i++) {
            boolean reached = i <= current;
            String dotBg = reached ? (allDone || i < current ? GOLD : INK) : "#E8E4DA";
            String dotFg = reached ? "#ffffff" : "#9b9b9b";
            String mark = (allDone || i < current) ? "&#10003;" : String.valueOf(i + 1);
            cells.append("""
                <td width="25%%" align="center" valign="top" style="padding:0 4px;">
                  <div style="width:30px;height:30px;line-height:30px;border-radius:50%%;background:%s;color:%s;font-size:13px;font-weight:700;margin:0 auto;">%s</div>
                  <p style="margin:8px 0 0;font-size:12px;font-weight:%s;color:%s;">%s</p>
                </td>
                """.formatted(dotBg, dotFg, mark, reached ? "700" : "400", reached ? "#111111" : "#9b9b9b", STAGE_LABELS.get(i)));
        }
        return """
            <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="margin:0 0 24px;border:1px solid #EEE9DD;border-radius:14px;">
              <tr><td style="padding:18px 10px;"><table role="presentation" width="100%%" cellpadding="0" cellspacing="0"><tr>%s</tr></table></td></tr>
            </table>
            """.formatted(cells);
    }

    private String detailsTable(IssueEntity issue) {
        String notes = blank(issue.getCustomIssue()) ? "—" : issue.getCustomIssue().trim();
        String[][] rows = {
            {"Name", issue.getName()},
            {"Phone", issue.getPhone()},
            {"Device", device(issue)},
            {"Problem", issue.getIssueType()},
            {"Notes", notes},
            {"Booked on", issue.getCreatedDate() == null ? "—" : issue.getCreatedDate().format(DATE_FMT)},
        };
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < rows.length; i++) {
            sb.append("""
                <tr><td style="padding:11px 16px;font-size:13px;color:#8a8a8a;width:36%%;%s">%s</td>
                    <td style="padding:11px 16px;font-size:14px;color:#111111;font-weight:600;%s">%s</td></tr>
                """.formatted(i > 0 ? "border-top:1px solid #F1EDE3;" : "", rows[i][0],
                              i > 0 ? "border-top:1px solid #F1EDE3;" : "", esc(rows[i][1])));
        }
        return """
            <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="margin:0 0 28px;border:1px solid #EEE9DD;border-radius:14px;border-collapse:separate;">%s</table>
            """.formatted(sb);
    }

    private String button(String label, String href) {
        return """
            <table role="presentation" cellpadding="0" cellspacing="0" align="center" style="margin:0 auto 8px;">
              <tr><td style="border-radius:999px;background:%s;">
                <a href="%s" style="display:inline-block;padding:14px 30px;font-size:14px;font-weight:700;color:%s;text-decoration:none;border-radius:999px;">%s &rarr;</a>
              </td></tr>
            </table>
            """.formatted(GOLD, esc(href), INK, esc(label));
    }

    private String layout(String preheader, String body) {
        String base = frontendUrl.replaceAll("/+$", "");
        String tel = brandPhone.replaceAll("[^0-9+]", "");
        return """
            <!DOCTYPE html>
            <html lang="en"><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="color-scheme" content="light"><title>%s</title></head>
            <body style="margin:0;padding:0;background:#F3EFE6;font-family:'Segoe UI',Roboto,Helvetica,Arial,sans-serif;-webkit-font-smoothing:antialiased;">
              <div style="display:none;max-height:0;overflow:hidden;opacity:0;">%s</div>
              <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="background:#F3EFE6;">
                <tr><td align="center" style="padding:28px 12px;">
                  <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="max-width:600px;background:#ffffff;border-radius:20px;overflow:hidden;box-shadow:0 12px 40px rgba(11,11,13,0.08);">
                    <tr><td align="center" style="background:%s;padding:30px 24px 26px;border-bottom:3px solid %s;">
                      <img src="cid:logo" width="72" height="72" alt="%s" style="display:block;width:72px;height:72px;border-radius:50%%;border:2px solid %s;">
                      <p style="margin:14px 0 0;font-family:Georgia,'Times New Roman',serif;font-size:24px;font-weight:700;color:#ffffff;">%s</p>
                      <p style="margin:6px 0 0;font-size:11px;letter-spacing:3px;color:%s;">ALL BRANDS · ONE DESTINATION</p>
                    </td></tr>
                    <tr><td style="padding:32px 30px 30px;">%s</td></tr>
                    <tr><td style="padding:0 30px 28px;">
                      <p style="margin:0;font-size:13px;line-height:1.7;color:#6b6b6b;text-align:center;">Questions about your repair? Call or WhatsApp us on <a href="tel:%s" style="color:#111111;font-weight:700;text-decoration:none;">%s</a></p>
                    </td></tr>
                    <tr><td style="background:%s;padding:24px 30px;text-align:center;">
                      <p style="margin:0;font-size:14px;font-weight:700;color:%s;">%s</p>
                      <p style="margin:6px 0 14px;font-size:12px;line-height:1.6;color:#a8a29e;">%s</p>
                      <p style="margin:0;font-size:12px;">
                        <a href="%s" style="color:#e8e2d0;text-decoration:none;">Website</a>
                        <span style="color:#5c5c5c;">&nbsp;·&nbsp;</span>
                        <a href="%s/createrequest?tab=track" style="color:#e8e2d0;text-decoration:none;">Track repair</a>
                        <span style="color:#5c5c5c;">&nbsp;·&nbsp;</span>
                        <a href="%s/termsconditions" style="color:#e8e2d0;text-decoration:none;">Terms &amp; Conditions</a>
                        <span style="color:#5c5c5c;">&nbsp;·&nbsp;</span>
                        <a href="%s/privacypolicy" style="color:#e8e2d0;text-decoration:none;">Privacy Policy</a>
                      </p>
                    </td></tr>
                  </table>
                  <p style="margin:18px 0 0;font-size:11px;line-height:1.6;color:#9b9488;max-width:520px;">You are receiving this email because you booked a repair with %s. &copy; %d %s. All rights reserved.</p>
                </td></tr>
              </table>
            </body></html>
            """.formatted(
                esc(brandName), esc(preheader),
                INK, GOLD, esc(brandName), GOLD, esc(brandName), GOLD,
                body,
                tel, esc(brandPhone),
                INK, GOLD, esc(brandName), esc(brandAddress),
                esc(base), esc(base), esc(base), esc(base),
                esc(brandName), Year.now().getValue(), esc(brandName));
    }

    // ── sending ──────────────────────────────────────────────────────

    private boolean canSend(IssueEntity issue) {
        if (blank(fromEmail)) {
            System.out.println("ℹ Email not configured (MAIL_USERNAME empty) — skipping email for " + issue.getTrackingId());
            return false;
        }
        return !blank(issue.getEmail());
    }

    private void send(IssueEntity issue, String subject, String preheader, String body) {
        String html = layout(preheader, body);
        String preview = issue.getTrackingId() + "_" + (subject.startsWith("Repair update") ? issue.getStatus().replace(' ', '-') : "Confirmed") + ".html";
        deliver(issue.getEmail().trim(), null, subject, html, preview, issue.getTrackingId());
    }

    private void deliver(String to, String replyTo, String subject, String html, String previewName, String logId) {
        savePreview(previewName, html);
        new Thread(() -> {
            try {
                MimeMessage message = mailSender.createMimeMessage();
                MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
                helper.setFrom(fromEmail, brandName);
                helper.setTo(to);
                if (replyTo != null) helper.setReplyTo(replyTo);
                helper.setSubject(subject);
                helper.setText(html, true);
                helper.addInline("logo", new ClassPathResource("mail/logo.png"), "image/png");
                mailSender.send(message);
                System.out.println("✅ Email '" + subject + "' sent");
            } catch (Exception e) {
                System.err.println("❌ Email send failed for " + logId + ": " + e.getMessage());
            }
        }).start();
    }

    private void savePreview(String name, String html) {
        if (blank(previewDir)) return;
        try {
            java.nio.file.Path dir = java.nio.file.Path.of(previewDir);
            java.nio.file.Files.createDirectories(dir);
            java.nio.file.Path logo = dir.resolve("logo.png");
            if (!java.nio.file.Files.exists(logo)) {
                try (var in = new ClassPathResource("mail/logo.png").getInputStream()) { java.nio.file.Files.copy(in, logo); }
            }
            java.nio.file.Files.writeString(dir.resolve(name), html.replace("cid:logo", "logo.png"));
        } catch (Exception e) {
            System.err.println("Preview save failed: " + e.getMessage());
        }
    }

    // ── helpers ──────────────────────────────────────────────────────

    private String trackUrl(IssueEntity issue) {
        return frontendUrl.replaceAll("/+$", "") + "/createrequest?track=" + issue.getTrackingId();
    }

    private static String device(IssueEntity i) {
        return ((i.getMobileBrand() == null ? "" : i.getMobileBrand()) + " " + (i.getMobileModel() == null ? "" : i.getMobileModel())).trim();
    }

    private static String firstName(String name) {
        return blank(name) ? "there" : name.trim().split("\\s+")[0];
    }

    private static boolean blank(String s) {
        return s == null || s.trim().isEmpty();
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }
}
