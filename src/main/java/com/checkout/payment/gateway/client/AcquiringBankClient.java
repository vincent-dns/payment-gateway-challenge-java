package com.checkout.payment.gateway.client;

public interface AcquiringBankClient {

  BankAuthorizationResult authorize(CardPayment payment);

}
