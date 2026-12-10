package com.krosera.demoshop.payment;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/** Calls the external card payment provider. */
@Component
public class PaymentGatewayClient {

    private static final Duration TIMEOUT = Duration.ofMillis(1500);
    private final RestClient client;

    public PaymentGatewayClient(@Value("${shop.payment.provider-url}") String providerUrl) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(TIMEOUT).build());
        factory.setReadTimeout(TIMEOUT);
        this.client = RestClient.builder().baseUrl(providerUrl).requestFactory(factory).build();
    }

    public void sendReceipt(long orderId) {
        try {
            client.post().uri("/provider/receipt?orderId={o}", orderId).retrieve().toBodilessEntity();
        } catch (ResourceAccessException e) {
            throw new PaymentProviderTimeoutException("Payment provider call failed: " + e.getMessage(), e);
        }
    }

    public String authorize(int amountCents) {
        try {
            return client.post().uri("/provider/authorize?amount={a}", amountCents).retrieve().body(String.class);
        } catch (ResourceAccessException e) {
            throw new PaymentProviderTimeoutException("Payment provider call failed: " + e.getMessage(), e);
        }
    }
}
