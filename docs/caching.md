# Caching

Back to the [README](../README.md)

Redis (Valkey) keeps copies of car searches, car details and analytics for 5 minutes. Postgres stays the source of truth.

## What is cached

| Cache | Holds | Evicted when an admin updates, deletes, approves or rejects a car |
|---|---|---|
| `car-search` | The first 5 pages of car searches with the frontend's page size (9), filtered by fuel, type or transmission, in any sort order | All of it |
| `car-detail` | One car | That car |
| `analytics-catalog` | Car counts for the admin analytics, also evicted when a car is created | All of it |
| `analytics-totals`, `analytics-growth`, `analytics-engagement`, `analytics-cars`, `analytics-preferences`, `analytics-funnel` | Analytics of user activity, one entry per period (totals has one entry) | Nothing: they expire after 5 minutes |

**Not cached:** searches with a keyword, price or seats (too many combinations), and anything about a user: logins, sessions, swipes, recommendations. A keyword of only spaces or hyphens counts as no keyword, so it does use the cache.

## When Redis is down

The app still works. `CacheFailures` logs at most one warning a minute, answers from the database and skips cache reads for 30 seconds before trying Redis again. Evictions are always tried, because a missed one would leave old data behind. `/api/health` does not look at Redis.

## When cached data can be old

Normal admin changes to cars show at once. A cached car can be out of date for up to 5 minutes in three cases:

- Redis could not be reached when an admin changed the car.
- A search that started just before the change stored its result just after it.
- The car was changed directly in the database, by SQL or a migration.

## Working with it

- **Page size:** if the frontend's page size changes, change `CarSearchCache.PAGE_SIZE` too, or searches are no longer cached.
- **Changing a cached class:** raise the version in `CacheConfig.PREFIX`, so entries in the old format are not read.
- **Turning it off:** set `SPRING_CACHE_TYPE` to `none`.
- **Seeing it work:** with the `dev` profile the log shows `No cache entry for key ...` for a miss and `Cache entry for key ... found` for a hit. Elsewhere, set `LOGGING_LEVEL_ORG_SPRINGFRAMEWORK_CACHE` to `TRACE`.
