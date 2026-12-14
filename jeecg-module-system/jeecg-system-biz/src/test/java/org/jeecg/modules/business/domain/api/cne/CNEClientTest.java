package org.jeecg.modules.business.domain.api.cne;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.*;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.anything;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;
import java.io.IOException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CNEClientTest {
    private final CNEClient api = spy(new CNEClient("1", "test"));
    private final MockRestServiceServer server = MockRestServiceServer.createServer(
            (RestTemplate) ReflectionTestUtils.getField(api, "http"));

    @Test
    void respectsRetryAfterAndRecoversFromBusinessLimit() throws Exception {
        doNothing().when(api).pause(anyLong());
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.RETRY_AFTER, "5");
        server.expect(anything()).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).headers(headers));
        server.expect(anything()).andRespond(withSuccess("{\"ReturnValue\":0,\"cMess\":\"请求过于频繁\"}", MediaType.APPLICATION_JSON));
        server.expect(anything()).andRespond(withSuccess("{\"ReturnValue\":100,\"Response_Info\":{\"Number\":\"3A5V1\",\"trackingNbr\":\"FINAL\"}}", MediaType.APPLICATION_JSON));
        assertEquals("FINAL", api.lastMile("3A5V1"));
        verify(api).pause(5000);
        verify(api).pause(2000);
        verify(api, times(3)).request(eq("GetTrackNumber"), eq("3A5V1"), anyLong());
        server.verify();
    }

    @Test
    void stopsAfterThreeRetries() throws Exception {
        doNothing().when(api).pause(anyLong());
        for (int i = 0; i < 4; i++) server.expect(anything()).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        assertThrows(CNEClient.RateLimitException.class, () -> api.track("FINAL"));
        verify(api).pause(1000);
        verify(api).pause(2000);
        verify(api).pause(4000);
        server.verify();
    }

    @Test
    void noRetryOnInvalidCredentials() throws Exception {
        server.expect(anything()).andRespond(withSuccess("{\"ReturnValue\":0,\"cMess\":\"签名错误\"}", MediaType.APPLICATION_JSON));
        assertThrows(IOException.class, () -> api.track("FINAL"));
        verify(api, never()).pause(anyLong());
    }

    @Test
    void abortsInsteadOfRetryingBeforeLongCooldown() throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.RETRY_AFTER, "120");
        server.expect(anything()).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).headers(headers));
        assertThrows(CNEClient.RateLimitException.class, () -> api.track("FINAL"));
        verify(api, never()).pause(anyLong());
    }

    @Test
    void signsRequestAndRejectsMissingCredentials() {
        assertThrows(IllegalStateException.class, () -> new CNEClient("", "").validateConfiguration());
        CNEClient client = new CNEClient("1", "3");
        assertEquals("202cb962ac59075b964b07152d234b70", client.request("ClientTrack", "X", 2).get("MD5").asText());
        assertEquals("en", client.request("ClientTrack", "X", 2).get("lan").asText());
    }

    @Test
    void onlyAcceptsMatchingInternalNumberAndRealLastMile() throws Exception {
        CNEClient client = spy(new CNEClient("1", "test"));
        ObjectMapper json = new ObjectMapper();
        doReturn(json.readTree("{\"Response_Info\":{\"Number\":\"3A5V1\",\"trackingNbr\":\"3A5V1\"}}"),
                json.readTree("{\"Response_Info\":{\"Number\":\"3A5V1\",\"trackingNbr\":\"FINAL\"}}"))
                .when(client).post(anyString(), eq("GetTrackNumber"), anyString());
        assertNull(client.lastMile("3A5V1"));
        assertEquals("FINAL", client.lastMile("3A5V1"));
        assertThrows(IOException.class, () -> client.lastMile("3A5V2"));
    }
}
