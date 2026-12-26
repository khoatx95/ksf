select
    orders.order_id,
    orders.order_status,
    orders.amount_cents,
    orders.currency_code,
    orders.occurred_at as order_changed_at,
    count(shipments.shipment_id) as shipment_count,
    count(shipments.shipment_id) filter (
        where shipments.shipment_state = 'DELIVERED'
    ) as delivered_count,
    max(shipments.occurred_at) as shipment_changed_at
from {{ ref('int_orders_latest') }} as orders
left join {{ ref('int_shipments_latest') }} as shipments
    on orders.order_id = shipments.order_id
group by
    orders.order_id,
    orders.order_status,
    orders.amount_cents,
    orders.currency_code,
    orders.occurred_at
