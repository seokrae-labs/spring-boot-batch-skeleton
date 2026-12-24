merge into merchant_contracts c
using (values
    ('M001', 0.03, 2),
    ('M002', 0.025, 1)
) as s (merchant_id, fee_rate, payout_business_days)
on c.merchant_id = s.merchant_id
when not matched then
    insert (merchant_id, fee_rate, payout_business_days)
    values (s.merchant_id, s.fee_rate, s.payout_business_days);

merge into transactions t
using (values
    ('T000', 'M001', 'APPROVAL', 10000, timestamp with time zone '2026-03-31 10:00:00+09:00'),
    ('T001', 'M001', 'APPROVAL', 10000, timestamp with time zone '2026-04-01 10:00:00+09:00'),
    ('T002', 'M001', 'APPROVAL', 20000, timestamp with time zone '2026-04-01 11:00:00+09:00'),
    ('T003', 'M001', 'CANCEL', -10000, timestamp with time zone '2026-04-01 15:00:00+09:00'),
    ('T004', 'M002', 'APPROVAL', 40000, timestamp with time zone '2026-04-01 16:00:00+09:00')
) as s (transaction_id, merchant_id, type, amount, transacted_at)
on t.transaction_id = s.transaction_id
when not matched then
    insert (transaction_id, merchant_id, type, amount, transacted_at)
    values (s.transaction_id, s.merchant_id, s.type, s.amount, s.transacted_at);

merge into settlements t
using (values
    ('T000', 'M001', 'APPROVAL', timestamp with time zone '2026-03-31 10:00:00+09:00',
     date '2026-03-31', date '2026-04-02', 10000, 0.03, 300, 30, 9670)
) as s (transaction_id, merchant_id, type, transacted_at, sold_date, payout_date,
        amount, fee_rate, fee, vat, payout_amount)
on t.transaction_id = s.transaction_id
when not matched then
    insert (transaction_id, merchant_id, type, transacted_at, sold_date, payout_date,
            amount, fee_rate, fee, vat, payout_amount)
    values (s.transaction_id, s.merchant_id, s.type, s.transacted_at, s.sold_date, s.payout_date,
            s.amount, s.fee_rate, s.fee, s.vat, s.payout_amount);
