package org.jeecg.modules.business.domain.api.cne;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.DigestUtils;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.client.HttpClientErrorException;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.regex.Pattern;

@Slf4j
@Component
public class CNEClient {
    private static final int MAX_RETRIES = 3;
    private static final Pattern THROTTLED = Pattern.compile(
            "限流|频繁|频率过高|(?:访问|调用|请求)(?:次数|频率|量).*(?:超|限制)|too many requests|rate[ _-]?limit|throttl",
            Pattern.CASE_INSENSITIVE);

    public static class RateLimitException extends IOException {
        public RateLimitException(String method) {
            super("CNE rate limit persists or requires a longer cooldown for " + method);
        }
    }
    private static final ObjectMapper JSON = new ObjectMapper();
    private final String id;
    private final String token;
    private final RestTemplate http;

    public CNEClient(@Value("${cne.ic-id:}") String id, @Value("${cne.api-token:}") String token) {
        this.id = id.trim();
        this.token = token.trim();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(15000);
        http = new RestTemplate(factory);
    }

    public void validateConfiguration() {
        if (id.isEmpty() || token.isEmpty()) {
            throw new IllegalStateException("Configure cne.ic-id and cne.api-token before running CNETrackingJob");
        }
    }

    ObjectNode request(String method, String number, long timestamp) {
        validateConfiguration();
        ObjectNode body = JSON.createObjectNode();
        body.put("RequestName", method).put("icID", id).put("TimeStamp", timestamp)
                .put("MD5", DigestUtils.md5DigestAsHex((id + timestamp + token).getBytes(StandardCharsets.UTF_8)))
                .put("cNo", number);
        if ("ClientTrack".equals(method)) body.put("lan", "en");
        return body;
    }

    JsonNode post(String url, String method, String number) throws IOException, InterruptedException {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        for (int retry = 0; ; retry++) {
            byte[] body = JSON.writeValueAsBytes(request(method, number, System.currentTimeMillis()));
            HttpHeaders responseHeaders;
            try {
                ResponseEntity<byte[]> response = http.postForEntity(url, new HttpEntity<>(body, headers), byte[].class);
                JsonNode result = response.hasBody() ? JSON.readTree(response.getBody()) : null;
                if (result != null && result.path("ReturnValue").asInt() > 0) return result;
                if (result == null || !THROTTLED.matcher(result.path("cMess").asText("")).find()) {
                    throw new IOException("CNE rejected " + method);
                }
                responseHeaders = response.getHeaders();
            } catch (HttpClientErrorException ex) {
                if (ex.getRawStatusCode() != 429) throw ex;
                responseHeaders = ex.getResponseHeaders();
            }
            long delay = Math.max(1000L << retry, retryAfterMillis(responseHeaders));
            if (retry >= MAX_RETRIES || delay > 60000) throw new RateLimitException(method);
            log.warn("CNE {} rate limited, retry {}/{} in {} ms", method, retry + 1, MAX_RETRIES, delay);
            pause(delay);
        }
    }

    void pause(long millis) throws InterruptedException {
        Thread.sleep(millis);
    }

    private static long retryAfterMillis(HttpHeaders headers) {
        String value = headers == null ? null : headers.getFirst(HttpHeaders.RETRY_AFTER);
        if (value == null) return 0;
        try {
            return java.util.concurrent.TimeUnit.SECONDS.toMillis(Long.parseLong(value.trim()));
        } catch (NumberFormatException ignored) {
            try {
                return ZonedDateTime.parse(value.trim(), DateTimeFormatter.RFC_1123_DATE_TIME)
                        .toInstant().toEpochMilli() - System.currentTimeMillis();
            } catch (DateTimeParseException invalidDate) {
                return 0;
            }
        }
    }

    public String lastMile(String internal) throws IOException, InterruptedException {
        JsonNode info = post("https://api.cne.com/cgi-bin/EmsData.dll?DoApi", "GetTrackNumber", internal)
                .path("Response_Info");
        if (!internal.equalsIgnoreCase(info.path("Number").asText("").trim())) {
            throw new IOException("CNE internal number mismatch");
        }
        String number = info.path("trackingNbr").asText("").trim();
        return number.isEmpty() || isInternal(number) ? null : number;
    }

    public static boolean isInternal(String number) {
        return number != null && number.regionMatches(true, 0, "3A5V", 0, 4);
    }

    public JsonNode track(String number) throws IOException, InterruptedException {
        JsonNode result = post("https://apitracking.cne.com/client/track", "ClientTrack", number);
        if (!number.equalsIgnoreCase(result.path("Response_Info").path("trackingNbr").asText("").trim())
                || !result.path("trackingEventList").isArray()) {
            throw new IOException("Invalid CNE tracking response");
        }
        return result;
    }
}
