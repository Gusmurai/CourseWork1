package ru.kafpin.eventplanner.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.Map;

/** Отправляет Push через FCM HTTP v1 с OAuth-токеном сервисного аккаунта. */
@Service
class FirebasePushService {
    private static final String TOKEN_URL = "https://oauth2.googleapis.com/token";
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ObjectMapper json;
    private final String credentialsPath;
    private String projectId;
    private String accessToken;
    private Instant expiresAt = Instant.EPOCH;

    FirebasePushService(ObjectMapper json, @Value("${application.notifications.firebase-credentials}") String path) {
        this.json = json;
        this.credentialsPath = path;
    }

    boolean isEnabled() {
        return !credentialsPath.isBlank();
    }

    /** @return false, если Firebase подтвердил, что токен устройства больше недействителен */
    boolean send(String token, String subject, String body) throws Exception {
        String bearer = getAccessToken();
        var message = Map.of("message", Map.of(
                "token", token, "notification", Map.of("title", subject, "body", body)));
        var request = request("https://fcm.googleapis.com/v1/projects/" + projectId + "/messages:send")
                .header("Authorization", "Bearer " + bearer)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(message))).build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() == 200) {
            return true;
        }
        if (response.statusCode() == 404) {
            for (JsonNode detail : json.readTree(response.body()).path("error").path("details")) {
                if ("UNREGISTERED".equals(detail.path("errorCode").asText())) {
                    return false;
                }
            }
        }
        if (response.statusCode() == 401) {
            expiresAt = Instant.EPOCH;
        }
        throw new IllegalStateException("FCM HTTP " + response.statusCode());
    }

    private synchronized String getAccessToken() throws Exception {
        Instant now = Instant.now();
        if (now.isBefore(expiresAt.minusSeconds(60))) {
            return accessToken;
        }
        JsonNode credentials = json.readTree(Files.readString(Path.of(credentialsPath)));
        projectId = credentials.required("project_id").asText();
        String pem = credentials.required("private_key").asText()
                .replace("-----BEGIN PRIVATE KEY-----", "").replace("-----END PRIVATE KEY-----", "")
                .replaceAll("\\s", "");
        var privateKey = KeyFactory.getInstance("RSA")
                .generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(pem)));
        String assertion = Jwts.builder()
                .setIssuer(credentials.required("client_email").asText())
                .setAudience(TOKEN_URL)
                .claim("scope", "https://www.googleapis.com/auth/firebase.messaging")
                .setIssuedAt(Date.from(now))
                .setExpiration(Date.from(now.plusSeconds(3600)))
                .signWith(privateKey, SignatureAlgorithm.RS256)
                .compact();
        var request = request(TOKEN_URL).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Ajwt-bearer&assertion="
                                + URLEncoder.encode(assertion, StandardCharsets.UTF_8))).build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IllegalStateException("Google OAuth HTTP " + response.statusCode());
        }
        var result = json.readTree(response.body());
        accessToken = result.required("access_token").asText();
        expiresAt = now.plusSeconds(result.required("expires_in").asLong());
        return accessToken;
    }

    private HttpRequest.Builder request(String url) {
        return HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10));
    }
}

