package com.checkout.payment.gateway.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.context.properties.bind.validation.BindValidationException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.web.client.RestTemplateBuilder;

class BankHttpPropertiesTest {

  private final ApplicationContextRunner runner = new ApplicationContextRunner()
      .withUserConfiguration(ApplicationConfiguration.class)
      .withBean(RestTemplateBuilder.class, () -> new RestTemplateBuilder())
      .withPropertyValues(
          "bank.http.connect-timeout=1ms",
          "bank.http.read-timeout=1ms",
          "bank.http.connection-request-timeout=1ms",
          "bank.http.max-connections=1",
          "bank.http.max-connections-per-route=1");

  @Test
  void startsWithMinimumTimeoutsAndPoolLimits() {
    runner.run(context -> assertThat(context).hasSingleBean(CloseableHttpClient.class));
  }

  @ParameterizedTest
  @CsvSource({
      "connect-timeout, 0ms", "connect-timeout, -1s",
      "read-timeout, 0s", "read-timeout, -1ms",
      "connection-request-timeout, 0s", "connection-request-timeout, -1ms",
      "read-timeout, 999us",
      "max-connections, 0", "max-connections, -1",
      "max-connections-per-route, 0", "max-connections-per-route, -1"
  })
  void rejectsInvalidSettingsAtStartup(String property, String value) {
    runner.withPropertyValues("bank.http." + property + "=" + value).run(context -> {
      assertThat(context).hasFailed();
      assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(BindValidationException.class);
    });
  }
}
