package com.checkout.payment.gateway.client;

/** Bank integration failures. A failure alone does not establish whether a retry is safe. */
public enum BankErrorType {
  /** The bank rejected the gateway's request at the HTTP level. */
  INVALID_REQUEST,
  /** The bank reported a server error or rate limit. */
  UNAVAILABLE,
  /** The client could not lease a connection in time. */
  CONNECTION_POOL_TIMEOUT,
  /** The client could not establish a connection in time. */
  CONNECT_TIMEOUT,
  /** Waiting for data timed out. The bank may already have authorized the payment. */
  READ_TIMEOUT,
  /** A transport failure without a more specific classification. */
  COMMUNICATION_ERROR,
  /** The bank response did not satisfy the authorization protocol. */
  INVALID_RESPONSE
}
