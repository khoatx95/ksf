# 8. Caching patterns

## What

Patterns for reducing latency and database workload.

Source: [Spring Boot Patterns — shared conversation](https://chatgpt.com/s/t_6b0e15c25760819189272bde9cb43ce3).

## Why

They address repeated expensive reads and latency while managing the risk of stale or inconsistent values.

## Where

Apply them between callers and authoritative stores, including local and shared cache layers.

## When

Use them when measured access patterns justify caching and the operation has an explicit freshness contract.

## How

| Pattern | Purpose |
|---|---|
| Cache-Aside | Load and cache data on cache miss |
| Read-Through | Delegate data loading to the cache |
| Write-Through | Update cache and backing store synchronously |
| Write-Behind | Persist cached writes asynchronously |
| Refresh-Ahead | Refresh cached data proactively |
| Stale-While-Revalidate | Serve stale data while refreshing |
| Multi-Level Cache | Combine local and distributed caching |
| Cache Invalidation | Remove or update outdated cache entries |
| Singleflight | Deduplicate concurrent cache-loading operations |
| Negative Caching | Cache missing or negative results |
| TTL Jitter | Prevent simultaneous cache expiration |

Common Spring Boot technologies: Caffeine, Redis, Redisson and Spring Cache.

```mermaid
flowchart TD
    application["Spring Boot Application"] --> local["L1 — Caffeine<br/>Local memory"]
    local -->|Miss| distributed["L2 — Redis<br/>Distributed cache"]
    distributed -->|Miss| database["PostgreSQL<br/>Source of truth"]
```

Multi-level cache combined with Cache-Aside.

## Trade-offs

Cache hits reduce dependency load; cache state adds invalidation, stale-read, warmup, and failure-handling complexity.

Related: [software factory pattern catalog](11-software-factory-pattern-catalog.md), [pattern conflicts and compatibility decisions](12-pattern-conflicts.md), and [principle conflicts and decisions](../principles/12-principle-conflicts.md).

## Anti-patterns

Treating a cache as authoritative unintentionally, combining write policies for one operation, and allowing simultaneous misses or expirations to overwhelm the store.

## Verification

Verify hit and miss behavior, expiry, concurrent loads, write visibility, invalidation across layers, and behavior when the cache is unavailable.
