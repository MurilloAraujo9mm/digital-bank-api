create table transfers (
    id                uuid           primary key,
    idempotency_key   varchar(100)   not null,
    source_account_id uuid           not null references accounts (id),
    target_account_id uuid           not null references accounts (id),
    amount            numeric(19, 2) not null,
    created_at        timestamptz    not null,
    constraint uk_transfers_idempotency_key unique (idempotency_key),
    constraint ck_transfers_amount_positive check (amount > 0),
    constraint ck_transfers_distinct_accounts check (source_account_id <> target_account_id)
);

create table movements (
    id                      uuid           primary key,
    account_id              uuid           not null references accounts (id),
    transfer_id             uuid           not null references transfers (id),
    counterparty_account_id uuid           not null references accounts (id),
    type                    varchar(10)    not null,
    amount                  numeric(19, 2) not null,
    balance_after           numeric(19, 2) not null,
    created_at              timestamptz    not null,
    constraint ck_movements_type check (type in ('DEBIT', 'CREDIT')),
    constraint ck_movements_amount_positive check (amount > 0)
);

-- Matches the statement query: one account, newest first
create index ix_movements_account_created_at on movements (account_id, created_at desc, id desc);
