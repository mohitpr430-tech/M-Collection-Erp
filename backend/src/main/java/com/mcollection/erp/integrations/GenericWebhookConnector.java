package com.mcollection.erp.integrations;

import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.Set;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Connector for the M COLLECTION official website (auth_method HMAC_WEBHOOK).
 * Official capability today: signed inbound webhooks (order.created /
 * order.cancelled / payment.updated / return.created) + push-style inventory
 * updates to a configured endpoint IF the website exposes one.
 * Everything else returns UNSUPPORTED — the website's pull APIs are not part
 * of this connector until the website team publishes them (documented in
 * CONNECTOR-CONTRACT.md).
 *
 * Signature scheme (WEBHOOK-SECURITY.md): hex HMAC-SHA256 of the RAW body
 * using the channel's HMAC secret, headers X-MC-Signature + X-MC-Timestamp
 * (epoch seconds). Timestamp tolerance 300 s.
 */
@Component
public class GenericWebhookConnector implements ChannelConnector {

    public static final long TIMESTAMP_TOLERANCE_SECONDS = 300;

    @Override
    public String channelType() {
        return "WEBSITE";
    }

    @Override
    public Set<String> capabilities() {
        return Set.of("authenticate", "testConnection", "processWebhook", "verifySignature");
    }

    @Override
    public ConnectorResult authenticate(SalesChannel channel, String credential) {
        if (credential == null || credential.length() < 16) {
            return ConnectorResult.failed("authenticate",
                    "An HMAC secret of at least 16 characters is required");
        }
        return ConnectorResult.success("authenticate", "HMAC secret accepted");
    }

    @Override
    public ConnectorResult testConnection(SalesChannel channel, String credential) {
        var auth = authenticate(channel, credential);
        if (!auth.isSuccess()) return auth;
        boolean hasUrl = channel.getBaseUrl() != null && !channel.getBaseUrl().isBlank();
        return ConnectorResult.success("testConnection",
                "Webhook connector configured — endpoint " + (hasUrl ? channel.getBaseUrl() : "(none; webhook-only)")
                        + ", secret stored",
                Map.of("webhookEndpoint", "/api/v1/public/webhooks/" + channel.getCode() + "/events"));
    }

    public static String computeSignature(String secret, String rawBody, String timestamp) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] out = mac.doFinal((timestamp + "." + rawBody).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : out) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("HMAC computation failed", e);
        }
    }

    public static boolean signatureValid(String secret, String rawBody, String timestamp, String signature) {
        if (signature == null || timestamp == null) return false;
        long ts;
        try {
            ts = Long.parseLong(timestamp.trim());
        } catch (NumberFormatException e) {
            return false;
        }
        long now = System.currentTimeMillis() / 1000;
        if (Math.abs(now - ts) > TIMESTAMP_TOLERANCE_SECONDS) return false; // replay window
        String expected = computeSignature(secret, rawBody == null ? "" : rawBody, timestamp.trim());
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                signature.trim().getBytes(StandardCharsets.UTF_8));
    }
}
