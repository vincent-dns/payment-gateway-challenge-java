/**
 * Defines the merchant-facing payment API models.
 *
 * <p>The gateway validates a {@link PaymentRequest} before contacting the bank.
 * Invalid input produces a {@link RejectedResponse}. A bank approval or decline
 * produces a {@link PaymentResponse}, which can also be retrieved by payment ID.
 * Other API failures use {@link ErrorResponse} and {@link ErrorCode}.
 */
package com.checkout.payment.gateway.model;
