package com.taskflow.worker.client;

import com.taskflow.api.spi.NonRetryableJobException;
import com.taskflow.worker.config.MallIntegrationProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Mall 内部客户端协议测试。
 */
class MallInternalApiClientTest {

    @Test
    void successShouldReturnDataAndSendInternalToken() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        server.expect(requestTo("http://mall:8080/api/internal/payment/reconcile"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Internal-Token", "secret"))
                .andRespond(withSuccess(
                        "{\"code\":200,\"message\":\"success\",\"data\":{\"paid\":2}}",
                        MediaType.APPLICATION_JSON));

        MallInternalApiClient client = new MallInternalApiClient(
                restTemplate, properties("secret"));
        var data = client.post(
                "/api/internal/payment/reconcile", Map.of("limit", 10));

        assertThat(data.path("paid").asInt()).isEqualTo(2);
        server.verify();
    }

    @Test
    void forbiddenBusinessCodeShouldBeNonRetryable() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        server.expect(requestTo("http://mall:8080/api/internal/statistics/daily"))
                .andRespond(withSuccess(
                        "{\"code\":403,\"message\":\"bad token\",\"data\":null}",
                        MediaType.APPLICATION_JSON));

        MallInternalApiClient client = new MallInternalApiClient(
                restTemplate, properties("wrong"));

        assertThatThrownBy(() -> client.post(
                "/api/internal/statistics/daily", Map.of()))
                .isInstanceOf(NonRetryableJobException.class);
    }

    private MallIntegrationProperties properties(String token) {
        MallIntegrationProperties properties = new MallIntegrationProperties();
        properties.setBaseUrl("http://mall:8080");
        properties.setInternalToken(token);
        return properties;
    }
}
