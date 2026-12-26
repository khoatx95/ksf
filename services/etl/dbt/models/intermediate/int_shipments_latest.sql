select distinct on (shipment_id)
    shipment_id,
    order_id,
    shipment_state,
    occurred_at
from {{ ref('stg_shipments') }}
order by shipment_id, occurred_at desc, event_time desc, event_id
