package com.mcollection.erp.it;

import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Minimal, dependency-light HTTP client for integration tests.
 * Returns raw status + parsed JSON so assertions stay readable.
 */
public final class TestHttp {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final HttpClient CLIENT = HttpClient.newHttpClient();

    public record Response(int status, String body) {
        public <T> T json(Class<T> type) {
            return MAPPER.readValue(body == null || body.isBlank() ? "{}" : body, type);
        }

        @SuppressWarnings("unchecked")
        public Map<String, Object> jsonMap() {
            return MAPPER.readValue(body == null || body.isBlank() ? "{}" : body, Map.class);
        }

        @SuppressWarnings("unchecked")
        public List<Map<String, Object>> jsonList() {
            return MAPPER.readValue(body == null || body.isBlank() ? "[]" : body, List.class);
        }
    }

    public static Response request(String method, String url, String token, String jsonBody) {
        return request(method, url, token, jsonBody, "application/json");
    }

    /** POST with an Idempotency-Key header (duplicate-submission guard testing). */
    public static Response post(String url, String token, Object body, String idempotencyKey) {
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url));
            b.header("Content-Type", "application/json");
            b.header("Accept", "application/json");
            if (token != null && !token.isBlank()) b.header("Authorization", "Bearer " + token);
            if (idempotencyKey != null && !idempotencyKey.isBlank()) b.header("Idempotency-Key", idempotencyKey);
            b = b.method("POST", HttpRequest.BodyPublishers.ofString(MAPPER.writeValueAsString(body), StandardCharsets.UTF_8));
            HttpResponse<String> res = CLIENT.send(b.build(), HttpResponse.BodyHandlers.ofString());
            return new Response(res.statusCode(), res.body());
        } catch (Exception e) {
            throw new RuntimeException("POST " + url + " failed: " + e.getMessage(), e);
        }
    }

    public static Response request(String method, String url, String token, String jsonBody, String accept) {
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url));
            b.header("Content-Type", "application/json");
            b.header("Accept", accept);
            if (token != null && !token.isBlank()) b.header("Authorization", "Bearer " + token);
            if (jsonBody == null) {
                b = b.method(method, HttpRequest.BodyPublishers.noBody());
            } else {
                b = b.method(method, HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8));
            }
            HttpResponse<String> res = CLIENT.send(b.build(), HttpResponse.BodyHandlers.ofString());
            return new Response(res.statusCode(), res.body());
        } catch (Exception e) {
            throw new RuntimeException("HTTP " + method + " " + url + " failed: " + e.getMessage(), e);
        }
    }

    public record BinaryResponse(int status, String contentType, byte[] body) {
    }

    /** Fetch a binary resource (e.g. PNG rendering) with a browser-like Accept header. */
    public static BinaryResponse getBinary(String url, String token) {
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url));
            b.header("Accept", "image/png,image/*;q=0.9,*/*;q=0.8");
            if (token != null && !token.isBlank()) b.header("Authorization", "Bearer " + token);
            HttpResponse<byte[]> res = CLIENT.send(b.build(), HttpResponse.BodyHandlers.ofByteArray());
            return new BinaryResponse(res.statusCode(),
                    res.headers().firstValue("Content-Type").orElse(""), res.body());
        } catch (Exception e) {
            throw new RuntimeException("GET " + url + " failed: " + e.getMessage(), e);
        }
    }

    /** Raw-body POST with arbitrary headers and NO auth — for signed webhook intake. */
    public static Response postRaw(String url, java.util.Map<String, String> headers, String rawBody) {
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url));
            b.header("Content-Type", "application/json");
            b.header("Accept", "application/json");
            for (var e : headers.entrySet()) b.header(e.getKey(), e.getValue());
            b = b.method("POST", HttpRequest.BodyPublishers.ofString(rawBody, StandardCharsets.UTF_8));
            HttpResponse<String> res = CLIENT.send(b.build(), HttpResponse.BodyHandlers.ofString());
            return new Response(res.statusCode(), res.body());
        } catch (Exception e) {
            throw new RuntimeException("POST " + url + " failed: " + e.getMessage(), e);
        }
    }

    public static Response get(String url, String token) {
        return request("GET", url, token, null);
    }

    public static Response post(String url, String token, Object body) {
        return request("POST", url, token, MAPPER.writeValueAsString(body));
    }

    public static Response put(String url, String token, Object body) {
        return request("PUT", url, token, MAPPER.writeValueAsString(body));
    }

    public static Response postMultipart(String url, String token, String fileField, String fileName,
                                         String content, String contentType) {
        String boundary = "----mcit" + UUID.randomUUID().toString().replace("-", "");
        String body = "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"" + fileField + "\"; filename=\"" + fileName + "\"\r\n"
                + "Content-Type: " + contentType + "\r\n\r\n"
                + content + "\r\n"
                + "--" + boundary + "--\r\n";
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
            if (token != null && !token.isBlank()) b.header("Authorization", "Bearer " + token);
            HttpResponse<String> res = CLIENT.send(b.build(), HttpResponse.BodyHandlers.ofString());
            return new Response(res.statusCode(), res.body());
        } catch (Exception e) {
            throw new RuntimeException("multipart POST " + url + " failed: " + e.getMessage(), e);
        }
    }
}
