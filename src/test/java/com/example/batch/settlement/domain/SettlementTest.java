package com.example.batch.settlement.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class SettlementTest {

    private static final MerchantContract CONTRACT = contract("0.03");
    private static final BusinessCalendar CALENDAR = new BusinessCalendar(Set.of());
    private static final Instant TRANSACTED_AT = instant("2026-04-01T10:00:00+09:00");

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
            "APPROVAL,  10000,  300,  30,  9670",
            "CANCEL,   -10000, -300, -30, -9670",
            "APPROVAL,      1,    0,   0,     1",
            "CANCEL,       -1,    0,   0,    -1",
            "APPROVAL,     33,    0,   0,    33",
            "APPROVAL,     34,    1,   0,    33",
            "APPROVAL,    333,    9,   0,   324",
            "CANCEL,     -333,   -9,   0,  -324",
            "APPROVAL,    334,   10,   1,   323",
            "CANCEL,     -334,  -10,  -1,  -323",
            "APPROVAL,    100,    3,   0,    97",
            "CANCEL,      -50,   -1,   0,   -49"
    })
    void calculatesFeeVatAndPayoutTruncatingTowardZero(
            TransactionType type, long amount, long fee, long vat, long payoutAmount) {
        Settlement settlement = settle(type, amount);

        assertThat(settlement.amount()).isEqualTo(amount);
        assertThat(settlement.fee()).isEqualTo(fee);
        assertThat(settlement.vat()).isEqualTo(vat);
        assertThat(settlement.payoutAmount()).isEqualTo(payoutAmount);
    }

    @ParameterizedTest
    @ValueSource(longs = {1, 99, 333, 9_999, 10_001, 123_456_789, Long.MAX_VALUE})
    void fullCancellationOffsetsApproval(long amount) {
        Settlement approval = settle(TransactionType.APPROVAL, amount);
        Settlement cancel = settle(TransactionType.CANCEL, -amount);

        assertThat(approval.amount() + cancel.amount()).isZero();
        assertThat(approval.fee() + cancel.fee()).isZero();
        assertThat(approval.vat() + cancel.vat()).isZero();
        assertThat(approval.payoutAmount() + cancel.payoutAmount()).isZero();
        assertThat(approval.payoutAmount()).isEqualTo(approval.amount() - approval.fee() - approval.vat());
    }

    @Test
    void keepsTransactionValuesAndAppliedFeeRate() {
        Settlement settlement = settle(TransactionType.APPROVAL, 10_000);

        assertThat(settlement.transactionId()).isEqualTo("T001");
        assertThat(settlement.merchantId()).isEqualTo("M001");
        assertThat(settlement.type()).isEqualTo(TransactionType.APPROVAL);
        assertThat(settlement.transactedAt()).isEqualTo(TRANSACTED_AT);
        assertThat(settlement.feeRate()).isEqualByComparingTo("0.03");
    }

    @Test
    void zeroFeeRatePaysFullAmount() {
        Settlement settlement = Settlement.of(
                transaction(TransactionType.APPROVAL, 10_000, TRANSACTED_AT), contract("0"), CALENDAR);

        assertThat(settlement.fee()).isZero();
        assertThat(settlement.vat()).isZero();
        assertThat(settlement.payoutAmount()).isEqualTo(10_000);
    }

    @ParameterizedTest
    @CsvSource({
            "2026-03-31T14:59:59Z, 2026-03-31, 2026-04-02",
            "2026-03-31T15:00:00Z, 2026-04-01, 2026-04-03",
            "2026-04-01T14:59:59Z, 2026-04-01, 2026-04-03",
            "2026-04-01T15:00:00Z, 2026-04-02, 2026-04-06"
    })
    void soldDateFollowsSeoulTimeAndPayoutDateFollowsSoldDate(
            Instant transactedAt, LocalDate soldDate, LocalDate payoutDate) {
        Settlement settlement = Settlement.of(
                transaction(TransactionType.APPROVAL, 10_000, transactedAt), CONTRACT, CALENDAR);

        assertThat(settlement.soldDate()).isEqualTo(soldDate);
        assertThat(settlement.payoutDate()).isEqualTo(payoutDate);
    }

    @Test
    void rejectsContractOfAnotherMerchant() {
        Transaction transaction = transaction(TransactionType.APPROVAL, 10_000, TRANSACTED_AT);
        MerchantContract other = new MerchantContract("M002", new BigDecimal("0.03"), 2);

        assertThatIllegalArgumentException()
                .isThrownBy(() -> Settlement.of(transaction, other, CALENDAR))
                .withMessageContaining("M001")
                .withMessageContaining("M002");
    }

    @ParameterizedTest
    @CsvSource({"APPROVAL, 0", "APPROVAL, -1", "CANCEL, 0", "CANCEL, 1"})
    void rejectsAmountWhoseSignDoesNotMatchType(TransactionType type, long amount) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> transaction(type, amount, TRANSACTED_AT));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-0.001", "1", "1.5"})
    void rejectsFeeRateOutOfRange(String feeRate) {
        assertThatIllegalArgumentException().isThrownBy(() -> contract(feeRate));
    }

    @Test
    void rejectsPayoutOnSoldDate() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new MerchantContract("M001", new BigDecimal("0.03"), 0));
    }

    @Test
    void isCreatedOnlyThroughTransactionAndContract() {
        assertThat(Settlement.class.getConstructors()).isEmpty();
    }

    private static Settlement settle(TransactionType type, long amount) {
        return Settlement.of(transaction(type, amount, TRANSACTED_AT), CONTRACT, CALENDAR);
    }

    private static Transaction transaction(TransactionType type, long amount, Instant transactedAt) {
        return new Transaction("T001", "M001", type, amount, transactedAt);
    }

    private static MerchantContract contract(String feeRate) {
        return new MerchantContract("M001", new BigDecimal(feeRate), 2);
    }

    private static Instant instant(String text) {
        return OffsetDateTime.parse(text).toInstant();
    }
}
