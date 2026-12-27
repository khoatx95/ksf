-- Each metric is defined here once; marts.yml says in words what it means (PRD-026 FR-001).
with days as (
    select
        changed_on as measured_on,
        currency as currency_code,
        sum(orders) as order_count,
        sum(amount_cents) / 100.0 as gross_revenue
    from {{ source('lakehouse', 'gold_order_totals') }}
    where status <> 'CANCELLED'
    group by changed_on, currency
)

select
    'gross_revenue' as metric_name,
    measured_on,
    currency_code,
    round(gross_revenue, 2) as metric_value
from days
union all
select
    'order_count' as metric_name,
    measured_on,
    currency_code,
    order_count as metric_value
from days
union all
select
    'average_order_value' as metric_name,
    measured_on,
    currency_code,
    round(gross_revenue / nullif(order_count, 0), 2) as metric_value
from days
