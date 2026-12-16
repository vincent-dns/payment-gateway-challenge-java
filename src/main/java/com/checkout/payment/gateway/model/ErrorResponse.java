package com.checkout.payment.gateway.model;

import lombok.Value;

@Value
public class ErrorResponse {

  ErrorCode code;

  String message;
}
