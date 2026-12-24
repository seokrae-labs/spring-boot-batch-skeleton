package com.example.batch.settlement.domain;

import java.math.BigDecimal;
import java.util.Objects;

public record MerchantContract(String merchantId, BigDecimal feeRate, int payoutBusinessDays) {

    public MerchantContract {
        Objects.requireNonNull(merchantId, "merchantId");
        Objects.requireNonNull(feeRate, "feeRate");
        if (feeRate.signum() < 0 || feeRate.compareTo(BigDecimal.ONE) >= 0) {
            throw new IllegalArgumentException("수수료율은 0 이상 1 미만이어야 합니다: " + feeRate);
        }
        if (payoutBusinessDays < 1) {
            throw new IllegalArgumentException("지급 영업일 수는 1 이상이어야 합니다: " + payoutBusinessDays);
        }
    }
}
