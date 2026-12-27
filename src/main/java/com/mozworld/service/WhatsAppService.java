package com.mozworld.service;

import com.mozworld.entity.IssueEntity;

/**
 * Automatic WhatsApp messages from the shop's WhatsApp Business number (Meta Cloud API).
 */
public interface WhatsAppService {

    /** Booking confirmation with the tracking ID, sent when a request is created. */
    void sendIssueNotification(IssueEntity issue);

    /** Status update, sent when staff change the status in the portal. */
    void sendStatusUpdate(IssueEntity issue, String message);
}
