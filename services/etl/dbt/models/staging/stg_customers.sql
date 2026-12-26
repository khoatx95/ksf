-- A change of a row: a deleted one has only its key.
select
    source_name,
    event_id,
    event_time,
    data ->> 'operation' = 'DELETE' as is_deleted,
    (data ->> 'changedAt')::timestamptz as changed_at,
    (data -> 'row' ->> 'customer_id')::bigint as customer_id,
    data -> 'row' ->> 'name' as customer_name,
    data -> 'row' ->> 'city' as city_name
from ({{ clean_events('customers') }}) as events
