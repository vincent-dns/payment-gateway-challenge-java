package com.checkout.payment.gateway.client;

public interface AcquiringBankClient {

  BankPaymentResponse authorize(BankPaymentRequest request);

}
