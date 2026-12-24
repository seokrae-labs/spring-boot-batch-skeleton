package com.example.batch.settlement.domain;

import java.time.LocalDate;

public interface TransactionRepository {

    AmountTotal totalBySoldDate(LocalDate soldDate);
}
