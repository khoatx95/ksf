select distinct on (order_id)
    order_id,
    order_status,
    amount_cents,
    currency_code,
    occurred_at
from {{ ref('stg_orders') }}
order by order_id, occurred_at desc, event_time desc, event_id
