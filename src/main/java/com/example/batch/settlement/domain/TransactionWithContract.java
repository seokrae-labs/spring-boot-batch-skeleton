package com.example.batch.settlement.domain;

import java.util.Objects;

public record TransactionWithContract(Transaction transaction, MerchantContract contract) {

    public TransactionWithContract {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(contract, "contract");
    }
}
