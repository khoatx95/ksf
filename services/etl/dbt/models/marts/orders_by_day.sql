-- From the lake, because it knows all days and the events here only the last 30 (FR-002).
select
    changed_on,
    status as order_status,
    currency as currency_code,
    orders as order_count,
    amount_cents
from {{ source('lakehouse', 'gold_order_totals') }}
