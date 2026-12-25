package com.mozworld.service;

import com.mozworld.entity.IssueEntity;

/**
 * WhatsApp service interface for sending WhatsApp messages
 * using Facebook Cloud API v23.0
 */
public interface WhatsAppService {

    /**
     * Send issue notification to customer's WhatsApp
     * @param issue The issue entity with customer details
     */
    void sendIssueNotification(IssueEntity issue);

    /**
     * Send status update message to customer's WhatsApp
     * @param phoneNumber Customer's phone number
     * @param trackingId Issue tracking ID
     * @param status Current status of the repair
     * @param message Additional message for the customer
     */
    void sendStatusUpdate(String phoneNumber, String trackingId, String status, String message);
}