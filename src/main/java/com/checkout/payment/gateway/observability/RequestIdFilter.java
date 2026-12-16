package com.checkout.payment.gateway.observability;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Reuses a valid request ID or generates one, echoes it in the response,
 * and scopes the logging context to the current request.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

  /** HTTP header used to receive and return the request ID. */
  public static final String HEADER = "X-Request-Id";

  /** Key used by the logging pattern to include the request ID in log entries. */
  public static final String MDC_KEY = "requestId";

  private static final Pattern VALID_REQUEST_ID = Pattern.compile("[A-Za-z0-9._-]{1,64}");

  /**
   * Sets the response header and exposes the request ID to downstream logging
   * on the current thread. Restores the previous MDC entry, or removes the
   * temporary entry, even if the filter chain throws.
   *
   * @param request the incoming HTTP request
   * @param response the response that carries the resolved request ID
   * @param chain the remaining filters and target servlet
   * @throws ServletException if downstream servlet processing fails
   * @throws IOException if downstream processing encounters an I/O error
   */
  @Override
  protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
      FilterChain chain) throws ServletException, IOException {

    String requestId = resolveRequestId(request.getHeader(HEADER));
    String previousId = MDC.get(MDC_KEY);
    try {
      MDC.put(MDC_KEY, requestId);
      response.setHeader(HEADER, requestId);
      chain.doFilter(request, response);
    } finally {
      if (previousId == null) {
        MDC.remove(MDC_KEY);
      } else {
        MDC.put(MDC_KEY, previousId);
      }
    }
  }

  /**
   * Accepts 1 to 64 ASCII letters, digits, periods, underscores or hyphens.
   * This restriction keeps control characters out of logs and response headers.
   *
   * @param incoming the incoming header value, or {@code null} if absent
   * @return the accepted value or a newly generated UUID
   */
  private static String resolveRequestId(String incoming) {
    if (incoming != null && VALID_REQUEST_ID.matcher(incoming).matches()) {
      return incoming;
    }
    return UUID.randomUUID().toString();
  }
}
