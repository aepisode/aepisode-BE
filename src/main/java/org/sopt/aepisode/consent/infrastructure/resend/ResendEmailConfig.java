package org.sopt.aepisode.consent.infrastructure.resend;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "consent.resend", name = "enabled", havingValue = "true")
public class ResendEmailConfig {

    @Bean
    public ResendEmailClient resendEmailClient(
            @Value("${consent.resend.api-key}") String apiKey,
            @Value("${consent.resend.from}") String from
    ) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        var requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(5));

        return new ResendEmailClient(new RestTemplate(requestFactory), apiKey, from);
    }
}
