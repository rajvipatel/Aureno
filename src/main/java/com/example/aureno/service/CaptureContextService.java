package com.example.aureno.service;

import com.example.aureno.model.RequestData;
import org.apache.commons.codec.binary.Base64;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.TimeZone;

@Service
public class CaptureContextService {

    private static final org.slf4j.Logger logger = org.slf4j.LoggerFactory.getLogger(CaptureContextService.class);

    private final String requestHost;
    private final String merchantId;
    private final String merchantKeyId;
    private final String merchantSecretKey;

    public CaptureContextService(
            @Value("${app.request-host:apitest.cybersource.com}") String requestHost,
            @Value("${app.merchant-id:testrest}") String merchantId,
            @Value("${app.merchant-key-id:08c94330-f618-42a3-b09d-e1e43be5efda}") String merchantKeyId,
            @Value("${app.merchant-secret-key:yBJxy6LjM2TmcPGu+GaJrHtkke25fPpUX+UY6/L/1tE=}") String merchantSecretKey) {
        this.requestHost = requestHost;
        this.merchantId = merchantId;
        this.merchantKeyId = merchantKeyId;
        this.merchantSecretKey = merchantSecretKey;
    }

    /**
     * Calls the CyberSource API to get a capture context using the provided request data
     * @param requestData The request data containing payload and headers
     * @return The JWT token from the API response
     */
    public String getCaptureContext(RequestData requestData) {
        try {
            String jsonPayload = requestData.getPayload();

            // Generate fresh authentication headers
            HttpHeaders headers = generateAuthHeaders(jsonPayload);

            logger.debug(" -- Using Freshly Generated Headers -- ");
            headers.forEach((key, value) -> logger.debug("\t{}: {}", key, value));

            logger.debug(" -- Request Payload -- ");
            logger.debug("{}", jsonPayload);

            HttpEntity<String> entity = new HttpEntity<>(jsonPayload, headers);

            RestTemplate restTemplate = new RestTemplate();
            ResponseEntity<String> response = restTemplate.exchange(
                    "https://" + requestHost + "/up/v1/capture-contexts",
                    HttpMethod.POST,
                    entity,
                    String.class
            );

            if (response.getStatusCode() == HttpStatus.OK || response.getStatusCode() == HttpStatus.CREATED) {
                logger.debug("Response: {}", response.getBody());
                return response.getBody();
            } else {
                logger.error("Error: {} - {}", response.getStatusCode(), response.getBody());
                throw new RuntimeException("Error calling Cybersource API: " + response.getStatusCode());
            }
        } catch (Exception e) {
            logger.error("Failed to get capture context", e);
            throw new RuntimeException("Failed to get capture context", e);
        }
    }

    /**
     * Generate fresh authentication headers for the request
     */
    private HttpHeaders generateAuthHeaders(String payload) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("Host", requestHost);

            // Generate current date in required format
            SimpleDateFormat sdf = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z");
            sdf.setTimeZone(TimeZone.getTimeZone("GMT"));
            String date = sdf.format(new Date());
            headers.set("v-c-date", date);

            // Generate digest
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(payload.getBytes(StandardCharsets.UTF_8));
            String digestHeader = "SHA-256=" + Base64.encodeBase64String(hash);
            headers.set("Digest", digestHeader);

            // Set merchant ID
            headers.set("v-c-merchant-id", merchantId);

            // Generate signature
            String signatureInput = "host: " + requestHost + "\n" +
                    "v-c-date: " + date + "\n" +
                    "request-target: post /up/v1/capture-contexts\n" +
                    "digest: " + digestHeader + "\n" +
                    "v-c-merchant-id: " + merchantId;

            // Use Java's built-in HMAC-SHA256
            javax.crypto.Mac hmacSha256 = javax.crypto.Mac.getInstance("HmacSHA256");
            javax.crypto.spec.SecretKeySpec secretKey = new javax.crypto.spec.SecretKeySpec(
                    Base64.decodeBase64(merchantSecretKey), "HmacSHA256");
            hmacSha256.init(secretKey);
            byte[] signatureBytes = hmacSha256.doFinal(signatureInput.getBytes(StandardCharsets.UTF_8));
            String signatureValue = Base64.encodeBase64String(signatureBytes);

            // Build the signature header using concatenation to avoid escaping issues
            StringBuilder sb = new StringBuilder();
            sb.append("keyid=\"").append(merchantKeyId).append("\", ");
            sb.append("algorithm=\"HmacSHA256\", ");
            sb.append("headers=\"host v-c-date request-target digest v-c-merchant-id\", ");
            sb.append("signature=\"").append(signatureValue).append("\"");

            headers.set("Signature", sb.toString());

            return headers;
        } catch (Exception e) {
            throw new RuntimeException("Error generating authentication headers", e);
        }
    }

    /**
     * For backward compatibility - not recommended for use
     */
    public String getCaptureContext(String jsonPayload) {
        throw new RuntimeException("This method requires headers. Use getCaptureContext(requestData) instead.");
    }
}
