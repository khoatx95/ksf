select
    source_name,
    event_id,
    event_time,
    data ->> 'shipmentId' as shipment_id,
    data ->> 'orderId' as order_id,
    data ->> 'state' as shipment_state,
    (data ->> 'occurredAt')::timestamptz as occurred_at
from ({{ clean_events('shipments') }}) as events
