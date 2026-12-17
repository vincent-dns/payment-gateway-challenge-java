package com.checkout.payment.gateway.config;

import com.checkout.payment.gateway.controller.PaymentAcceptInterceptor;
import java.time.Clock;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.util.Timeout;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Configures bank connection and read timeouts and a shared UTC clock
 * for expiry checks and payment timestamps.
 */
@Configuration
@EnableConfigurationProperties(BankHttpProperties.class)
public class ApplicationConfiguration implements WebMvcConfigurer {

  @Override
  public void addInterceptors(InterceptorRegistry registry) {
    registry.addInterceptor(new PaymentAcceptInterceptor());
  }

  /** Limits connection waits and prevents automatic replay of authorization requests. */
  @Bean(destroyMethod = "close")
  public CloseableHttpClient bankHttpClient(BankHttpProperties http) {
    var connection = ConnectionConfig.custom()
        .setConnectTimeout(Timeout.of(http.connectTimeout()))
        .setSocketTimeout(Timeout.of(http.readTimeout()))
        .build();
    var pool = PoolingHttpClientConnectionManagerBuilder.create()
        .setDefaultConnectionConfig(connection)
        .setMaxConnTotal(http.maxConnections())
        .setMaxConnPerRoute(http.maxConnectionsPerRoute())
        .build();
    var request = RequestConfig.custom()
        .setConnectionRequestTimeout(Timeout.of(http.connectionRequestTimeout()))
        .setResponseTimeout(Timeout.of(http.readTimeout()))
        .build();
    return HttpClients.custom()
        .setConnectionManager(pool)
        .setDefaultRequestConfig(request)
        .disableAutomaticRetries()
        .disableRedirectHandling()
        .disableCookieManagement()
        .build();
  }

  @Bean
  public RestTemplate restTemplate(RestTemplateBuilder builder,
      CloseableHttpClient bankHttpClient) {
    return builder.requestFactory(() -> new HttpComponentsClientHttpRequestFactory(bankHttpClient))
        .build();
  }

  @Bean
  public Clock clock() {
    return Clock.systemUTC();
  }
}
