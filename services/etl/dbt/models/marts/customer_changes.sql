select
    customer_id,
    changed_at,
    event_id as change_id,
    is_deleted,
    customer_name,
    city_name
from {{ ref('stg_customers') }}
