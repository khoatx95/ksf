{# The clean events of a dataset, each once: a sender or Kafka can repeat one (FR-001). #}
{% macro clean_events(dataset) -%}
    select distinct on (source_name, event_id)
        source_name,
        event_id,
        event_time,
        data
    from {{ source('raw', 'event') }}
    where dataset_name = '{{ dataset }}'
    order by source_name, event_id, event_time
{%- endmacro %}
