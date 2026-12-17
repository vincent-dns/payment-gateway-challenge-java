package com.checkout.payment.gateway.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/** Enforces JSON exclusions before request binding or payment side effects. */
public final class PaymentAcceptInterceptor implements HandlerInterceptor {

  @Override
  public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
      throws HttpMediaTypeNotAcceptableException {
    if (handler instanceof HandlerMethod method
        && PaymentController.class.isAssignableFrom(method.getBeanType())) {
      var headers = Collections.list(request.getHeaders(HttpHeaders.ACCEPT));
      if (!acceptsJson(MediaType.parseMediaTypes(headers))) {
        throw new HttpMediaTypeNotAcceptableException(List.of(MediaType.APPLICATION_JSON));
      }
    }
    return true;
  }

  // A specific exclusion overrides a positive wildcard quality, regardless of header order.
  private static boolean acceptsJson(List<MediaType> ranges) {
    if (ranges.isEmpty()) {
      return true;
    }
    return ranges.stream()
        .filter(range -> range.includes(MediaType.APPLICATION_JSON))
        .max(Comparator.comparingInt(PaymentAcceptInterceptor::specificity)
            .thenComparingDouble(MediaType::getQualityValue))
        .filter(range -> range.getQualityValue() > 0)
        .isPresent();
  }

  private static int specificity(MediaType range) {
    if (range.isWildcardType()) {
      return 0;
    }
    return range.isWildcardSubtype() ? 1 : 2;
  }
}
