# Admin analytics: what each number means

Back to the [README](../README.md)

Six `GET` endpoints under `/api/admin/analytics`, for admins only. `period` is `7d`, `30d` (default) or `all`; growth has no `all`, and totals has no period.

## The same for every number

- **Who counts:** only accounts with the role `USER` that are not deleted. Admins and everything they do are left out. Deactivated users count. Test accounts cannot be told apart from real ones, so they count too.
- **Days** start at midnight in India (`Asia/Kolkata`). Times are stored and returned in UTC. `7d` is today and the 6 days before it.
- **Period:** a session belongs to the day it started, and its swipes, answers and suggestions go with it.
- **Rates** are percentages from 0 to 100 with one decimal, and 0 when there is nothing to divide by. The counts are always next to them: 100% of 1 session says little.
- **Age:** up to 5 minutes, see `generatedAt`. Car counts change at once when an admin changes a car.

## The endpoints

| Endpoint | Number | What it counts | What to know |
|---|---|---|---|
| `/totals` | `users`, `verifiedUsers` | Registered accounts, and those that confirmed their email | Since the beginning |
| | `carsByStatus` | Cars per status | Deleted cars are only in `DELETED`, whatever their status was |
| | `sessions`, `swipes` | Active and completed sessions, all swipes | Sessions never expire, so an abandoned one stays active |
| `/growth` | `newUsers`, `newSessions` | Registrations and started sessions per day | Days without any are 0. Registrations include unverified accounts |
| `/engagement` | `completionRate` | Completed sessions / started sessions | Finishing early counts as completed. Sessions still in progress count as not completed |
| | `likeRate` | Likes / all swipes | |
| | `avgSwipesPerSession` | Swipes / started sessions | Includes sessions without a swipe. The maximum is 20 |
| `/cars` | `mostLiked`, `mostPassed` | The 10 cars with the most likes or passes | Users only swipe on cars recommended to them, so cars shown more often get more of both. Compare `likeRate` |
| | `mostSuggested` | Sessions in which the car was among the final 3 | Saved when the user opens the results, so unopened results are missing |
| | `available` | `false` if the car is deleted or not approved | Such cars stay in the list, because the swipes did happen |
| `/preferences` | `count`, `percent` | Sessions that gave this answer, as a share of sessions that answered the question | A user with 3 sessions counts 3 times. Answers nobody gave are 0 |
| `/funnel` | `registered` → `verified` → `startedSession` → `completedSession` | Users who **registered** in the period, and how far they have come by now | Each step requires the one before it. When somebody verified is not stored, so this is the state today |

## How it is built

- The numbers come from native SQL in `AnalyticsRepository`. JPQL has no `FILTER` and cannot group by the day in another time zone.
- Postgres does the counting; only the results are loaded. Each query is stopped after 5 seconds.
- Results are cached for 5 minutes, see [caching.md](caching.md).
- `AnalyticsQueryTest` checks every endpoint on a real Postgres against numbers counted by hand.
