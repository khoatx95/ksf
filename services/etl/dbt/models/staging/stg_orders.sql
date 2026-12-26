select
    source_name,
    event_id,
    event_time,
    data ->> 'orderId' as order_id,
    data ->> 'status' as order_status,
    (data ->> 'amountCents')::bigint as amount_cents,
    data ->> 'currency' as currency_code,
    (data ->> 'occurredAt')::timestamptz as occurred_at
from ({{ clean_events('orders') }}) as events
