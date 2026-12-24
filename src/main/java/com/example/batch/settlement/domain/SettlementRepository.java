package com.example.batch.settlement.domain;

import java.time.LocalDate;
import java.util.List;

public interface SettlementRepository {

    void saveAll(List<? extends Settlement> settlements);

    int deleteBySoldDate(LocalDate soldDate);

    AmountTotal totalBySoldDate(LocalDate soldDate);
}
