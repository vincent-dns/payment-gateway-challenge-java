package com.checkout.payment.gateway.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

public class RequestIdFilterTest {

  private final RequestIdFilter filter = new RequestIdFilter();

  @AfterEach
  void clearTestContext() {
    MDC.remove(RequestIdFilter.MDC_KEY);
    MDC.remove("traceId");
  }

  @Test
  void restoresOuterRequestIdAndPreservesOtherFields() throws Exception {
    MDC.put(RequestIdFilter.MDC_KEY, "outer");
    MDC.put("traceId", "trace-1");
    var request = new MockHttpServletRequest();
    request.addHeader(RequestIdFilter.HEADER, "inner");

    filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {
      assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isEqualTo("inner");
      assertThat(MDC.get("traceId")).isEqualTo("trace-1");
    });

    assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isEqualTo("outer");
    assertThat(MDC.get("traceId")).isEqualTo("trace-1");
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = "outer")
  void restoresContextWhenChainThrows(String previousId) {
    if (previousId != null) {
      MDC.put(RequestIdFilter.MDC_KEY, previousId);
    }
    var failure = new IOException("Request failed");
    var response = new MockHttpServletResponse();

    assertThatThrownBy(() -> filter.doFilter(new MockHttpServletRequest(), response, (req, res) -> {
      assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isNotBlank()
          .isEqualTo(response.getHeader(RequestIdFilter.HEADER));
      throw failure;
    })).isSameAs(failure);

    assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isEqualTo(previousId);
  }

  @Test
  void reusesValidIncomingRequestId() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader(RequestIdFilter.HEADER, "test-123");
    MockHttpServletResponse response = new MockHttpServletResponse();

    filter.doFilter(request, response, new MockFilterChain());

    assertThat(response.getHeader(RequestIdFilter.HEADER)).isEqualTo("test-123");
  }

  @Test
  void replacesRequestIdContainingNewline() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader(RequestIdFilter.HEADER, "abc\nINFO fake log line");
    MockHttpServletResponse response = new MockHttpServletResponse();

    filter.doFilter(request, response, new MockFilterChain());

    assertThat(response.getHeader(RequestIdFilter.HEADER))
        .isNotEqualTo("abc\nINFO fake log line")
        .matches("[0-9a-f-]{36}");
  }

  @Test
  void clearsMdcAfterRequest() throws Exception {
    filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(),
        new MockFilterChain());

    assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isNull();
  }

}
