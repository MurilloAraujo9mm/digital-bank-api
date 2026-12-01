create table accounts (
    id         uuid           primary key,
    name       varchar(120)   not null,
    balance    numeric(19, 2) not null,
    created_at timestamptz    not null,
    updated_at timestamptz    not null,
    constraint ck_accounts_balance_non_negative check (balance >= 0)
);

create index ix_accounts_name on accounts (name, id);
