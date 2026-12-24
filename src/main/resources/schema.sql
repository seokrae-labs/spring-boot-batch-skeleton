create table if not exists merchant_contracts (
    merchant_id          varchar(64)   primary key,
    fee_rate             decimal(9, 8) not null,
    payout_business_days int           not null
);

create table if not exists transactions (
    transaction_id varchar(64)                 primary key,
    merchant_id    varchar(64)                 not null,
    type           varchar(16)                 not null,
    amount         bigint                      not null,
    transacted_at  timestamp(6) with time zone not null
);

create index if not exists idx_transactions_transacted_at on transactions (transacted_at);

create table if not exists settlements (
    transaction_id varchar(64)                 primary key,
    merchant_id    varchar(64)                 not null,
    type           varchar(16)                 not null,
    transacted_at  timestamp(6) with time zone not null,
    sold_date      date                        not null,
    payout_date    date                        not null,
    amount         bigint                      not null,
    fee_rate       decimal(9, 8)               not null,
    fee            bigint                      not null,
    vat            bigint                      not null,
    payout_amount  bigint                      not null
);

create index if not exists idx_settlements_sold_date_merchant on settlements (sold_date, merchant_id);
