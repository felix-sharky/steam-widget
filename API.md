# Steam Widget — API Documentation

All endpoints are served from `https://steam-widget.com`.

---

## Widget

### `GET /widget/img`

Renders a Steam profile badge, game list, insight card set, or custom insight-card set as a PNG image.

| Parameter | Required | Default | Description |
|---|---|---|---|
| `id` | Yes | — | Steam account identifier (`SteamID64`, vanity/custom URL segment, or community ID). |
| `gameList` | No | `NONE` | Game list mode: `NONE`, `TOP_GAMES_TOTAL`, `TOP_GAMES_RECENT`, `RECENT_GAMES`. |
| `gameListSize` | No | `6` | Number of games shown. Values are clamped to `0..10`. |
| `insightCategory` | No | `NONE` | Insight mode: `NONE`, `ACTIVITY`, `PLAYTIME`, `GAMES`, `CUSTOM`. When set, insight cards are rendered instead of `gameList`. |
| `customCard` | No | — | Repeatable card key used when `insightCategory=CUSTOM`. Up to six selected cards are rendered in request order. |
| `style` | No | `STEAM` | Widget color style. See `GET /api/widget/styles` for the current list (currently `STEAM`, `MIDNIGHT`, `PASTEL`, `NEON`, `SUNSET`, `FOREST`, `CRIMSON`, `GOLD`, `MONOCHROME`, `PAPER`, `VIOLET`, `EMERALD`, `SYNTHWAVE`, `SLATE`). |
| `playingRightNow` | No | `true` | Include currently played game status. |
| `purpose` | No | `General` | Free-text tag used for analytics/hit segmentation. |
| `width` | No | `0` | Output width in pixels. `0` keeps original size. |

Response: PNG image · `Cache-Control: max-age=60, must-revalidate`

Example:

```text
/widget/img?id=lizard_darksoul&purpose=github_repo&width=900
/widget/img?id=lizard_darksoul&gameList=TOP_GAMES_TOTAL&gameListSize=6&style=MIDNIGHT&width=900
/widget/img?id=lizard_darksoul&insightCategory=PLAYTIME&style=FOREST&width=900
/widget/img?id=lizard_darksoul&insightCategory=CUSTOM&customCard=ACTIVITY_CURRENT_STREAK&customCard=PLAYTIME_ALLTIME&customCard=GAMES_MOST_PLAYED_YEAR&width=900
```

### `GET /api/widget/styles`

Lists the available `style` values for `GET /widget/img`, in display order.

Response:

```json
[
  { "id": "STEAM", "label": "Steam Blue" },
  { "id": "MIDNIGHT", "label": "Midnight" }
]
```

Custom insight card keys:

| Key | Card |
|---|---|
| `ACTIVITY_CURRENT_STREAK` | Current streak |
| `ACTIVITY_LONGEST_STREAK_YEAR` | Longest streak this year |
| `ACTIVITY_LONGEST_STREAK_ALLTIME` | Longest streak all-time |
| `ACTIVITY_MOST_ACTIVE_DAY` | Most active day |
| `ACTIVITY_MOST_ACTIVE_MONTH` | Most active month |
| `PLAYTIME_ALLTIME` | All-time playtime |
| `PLAYTIME_YEAR` | This year |
| `PLAYTIME_AVG_DAILY` | Average daily playtime this year |
| `PLAYTIME_BEST_DAY` | Best single day |
| `PLAYTIME_GAMES_YEAR` | Games this year |
| `PLAYTIME_GAMES_ALLTIME` | Games all-time |
| `GAMES_MOST_PLAYED_ALLTIME` | Most played game all-time |
| `GAMES_MOST_PLAYED_YEAR` | Most played game this year |
| `GAMES_LAST_PLAYED` | Last played game |
| `GAMES_STREAK_ALLTIME` | Longest game streak all-time |
| `GAMES_STREAK_YEAR` | Longest game streak this year |

---

## Play Tracking

### `GET /api/tracking/profile-month`

Monthly playtime aggregates for a profile.

| Parameter | Required | Description |
|---|---|---|
| `steamid` | Yes | Steam64 ID |
| `startDate` | No | Filter start date (`YYYY-MM-DD`) |
| `endDate` | No | Filter end date (`YYYY-MM-DD`) |

### `GET /api/tracking/profile-date`

Daily playtime aggregates for a profile.

| Parameter | Required | Description |
|---|---|---|
| `steamid` | Yes | Steam64 ID |
| `startDate` | No | Filter start date (`YYYY-MM-DD`) |
| `endDate` | No | Filter end date (`YYYY-MM-DD`) |

Examples:

```text
/api/tracking/profile-month?steamid=76561198000000000&startDate=2026-01-01&endDate=2026-12-31
/api/tracking/profile-date?steamid=76561198000000000&startDate=2026-05-01&endDate=2026-05-25
```

---

## Profile Insights

All insight endpoints require `steamid` (Steam64 ID) and return `404` if no data exists for the profile.

### `GET /api/tracking/online/daily` · `GET /api/tracking/online/last-seen` — Online status

Only for profiles that turned on online status tracking; `404` otherwise.

| Param | Description |
|---|---|
| `steamid` | SteamID64 (required) |
| `startDate`, `endDate` | `YYYY-MM-DD`, default the last 30 days (max range 366 days) |

`daily` returns `[{ "date": "2026-12-14", "onlineMinutes": 187 }, …]`, one entry per day. `last-seen` returns `{ "lastOnline": "2026-12-14T21:05:00" }`.

### `GET /api/tracking/insights/activity` — Streaks & Activity

| Field | Description |
|---|---|
| `currentStreakDays` | Number of consecutive days currently played |
| `currentStreakStart` / `currentStreakEnd` | Date range of the current streak |
| `longestStreakYearDays` | Longest streak in the current calendar year |
| `longestStreakYearStart` / `longestStreakYearEnd` | Date range of that streak |
| `longestStreakAlltimeDays` | All-time longest streak |
| `longestStreakAlltimeStart` / `longestStreakAlltimeEnd` | Date range of that streak |
| `mostActiveDow` | Day of week with the most play sessions this year |
| `mostActiveDowCount` | Number of sessions on that day |
| `mostActiveMonth` | Month with the most active days this year |
| `mostActiveMonthDays` | Number of active days in that month |

### `GET /api/tracking/insights/playtime` — Playtime Stats

| Field | Description |
|---|---|
| `alltimeHours` / `alltimeMinutes` | Total all-time playtime (from most recent cumulative counter) |
| `yearHours` / `yearMinutes` | Total playtime for the current calendar year |
| `avgDailyHours` / `avgDailyMinutes` | Average playtime per active day this year |
| `bestDayDate` | Date of the single highest playtime day |
| `bestDayHours` / `bestDayMinutes` | Playtime on that day |
| `uniqueGamesThisYear` | Number of distinct games played this year |
| `uniqueGamesAlltime` | Number of distinct games played all-time |

### `GET /api/tracking/insights/games` — Game Insights

| Field | Description |
|---|---|
| `mostPlayedAlltimeGame` | Game with the highest all-time playtime |
| `mostPlayedAlltimeHours` / `mostPlayedAlltimeMinutes` | Playtime for that game |
| `mostPlayedYearGame` | Game with the most playtime this year |
| `mostPlayedYearHours` / `mostPlayedYearMinutes` | Playtime for that game |
| `lastPlayedGame` | Most recently played game |
| `lastPlayedDate` | Date it was last played |
| `longestStreakAlltimeGame` | Game played on the most consecutive days all-time |
| `longestStreakAlltimeDays` | Length of that streak |
| `longestStreakAlltimeStart` / `longestStreakAlltimeEnd` | Date range of that streak |
| `longestStreakYearGame` | Game with the longest streak this year |
| `longestStreakYearDays` | Length of that streak |
| `longestStreakYearStart` / `longestStreakYearEnd` | Date range of that streak |

Examples:

```text
/api/tracking/insights/activity?steamid=76561198000000000
/api/tracking/insights/playtime?steamid=76561198000000000
/api/tracking/insights/games?steamid=76561198000000000
```

---

## Metrics

### Legacy — `GET /metric`

| Parameter | Required | Description |
|---|---|---|
| `id` | Yes | Steam account identifier |

- `Accept: application/json` → profile metric payload
- `Accept: */*` → hit count as plain number

### Legacy — `GET /metric/hits`

| Parameter | Required | Default | Description |
|---|---|---|---|
| `id` | Yes | — | Steam account identifier |
| `purpose` | No | `General` | Analytics tag |

### Profile Metrics — `GET /api/metrics/profile/*`

| Endpoint | Description | Required Params | Optional Params |
|---|---|---|---|
| `/api/metrics/profile/day` | Daily profile hit aggregates | `steam64id` | `startDate`, `endDate` (`YYYY-MM-DD`) |
| `/api/metrics/profile/month` | Monthly profile hit aggregates | `steam64id` | `startDate`, `endDate` (`YYYY-MM-DD`) |
| `/api/metrics/profile/year` | Yearly profile hit aggregates | `steam64id` | — |
| `/api/metrics/profile/full` | Full profile hit history | `steam64id` | — |

### Global Metrics — `GET /api/metrics/global/*`

- `/api/metrics/global/day`
- `/api/metrics/global/month`
- `/api/metrics/global/year`
- `/api/metrics/global/full`

---

## Native App Auth & Push

Endpoints used by the iOS/Android apps. The web session flow is unchanged.

### `GET /steam/login?app=1&redirect=steamwidget://auth`

Starts Steam OpenID login for a native app. `redirect` must be `steamwidget://auth` (anything else returns `400`). After Steam verifies the user the browser is sent to `steamwidget://auth?code=<one-time-code>` (or `?error=login_failed`). No cookie session is created.

### `POST /api/session/token`

Exchanges the one-time code (valid 2 minutes, single use) for a bearer token.

```json
{ "code": "…" }
```

Optionally include `"deviceName": "Felix's iPhone"`, shown in the account's list of sign-ins.

Response `200`: `{ "token": "…", "steamId": "7656…", "expiresAt": "2027-03-12T10:00:00Z", "accountId": "…" }`. The token is an account token: it lasts 90 days and is extended while it is used. `steamId` is `null` for an account without a linked Steam account. `401` for an unknown, used or expired code.

Authenticated endpoints accept `Authorization: Bearer <token>` in place of the session cookie (`GET /api/session/me`, `/api/push/*`, `/api/account/*`). Tokens issued before accounts existed keep working until they expire.

### `POST /api/session/upgrade`

Swaps a token issued before accounts existed (sent as the bearer token) for an account token, and revokes the old one. Optional body `{ "deviceName": "…" }`. Response `200` like `POST /api/session/token`; `401` when the bearer is not such a token.

### `DELETE /api/session/token`

Revokes the bearer token sent in the `Authorization` header. Response `204`.

## Accounts

A person signs in to a steam-widget account; their Steam account is linked to it and connects it to the existing profile, widget and tracking data. Every endpoint below works with the web session cookie or an app bearer token and answers `401` when signed out. Cookie-authenticated writes are refused with `403` when the browser's `Origin` is another host.

Changes that delete something need explicit confirmation. Without it the answer is `428` with what the change would do:

```json
{ "error": "confirmation_required", "action": "disable_tracking", "message": "Recording stops now and …" }
```

### `GET /api/account/me`

```json
{ "accountId": "…", "displayName": "Felix", "email": null, "steamId": "7656…",
  "identities": [{ "provider": "STEAM", "linkedAt": "2026-12-13T10:00:00Z" }], "tracking": true }
```

`steamId` and `tracking` are `null` until a Steam account is linked.

### `GET /api/account/tracking` · `PUT /api/account/tracking`

Play tracking for the account's Steam ID: `{ "steamId": "7656…", "enabled": true }`. `PUT` takes `{ "enabled": false, "confirmed": true }`. Without `"confirmed": true` the answer is `428`; asking for the current state is a no-op `200`. Turning tracking off deletes all recorded play data (the monthly, daily and insight aggregates are views over it). `409` `{ "error": "steam_not_linked" }` without a linked Steam account.

### `GET /api/account/profile-page` · `PUT /api/account/profile-page`

Who can see the account's page, stats and Wrapped, and how the public page looks: `{ "steamId": "7656…", "claimed": true, "audience": "PUBLIC", "showNowPlaying": true, "showHeadlineStats": true, "showTopGames": true }`. `audience` is `PUBLIC` (default), `FRIENDS` (signed-in Steam friends of the owner) or `PRIVATE` (only the owner). `PUT` takes any subset of these fields and changes only those; the three `show…` sections need a claimed page (`409` `{ "error": "not_claimed" }`). Claiming makes the page indexable (when public); un-claiming resets the sections, but keeps `audience`.

### Audience enforcement

`FRIENDS` and `PRIVATE` apply to the `/u/{id}` page (answered `403` with a notice page) and to `/api/tracking/*` and `/api/metrics/profile/*` (which feed Playing Stats, Wrapped and Profile Metrics): `403 { "error": "profile_not_public", "visibility": "FRIENDS", "reason": "SIGN_IN_REQUIRED" }` (`reason` is `SIGN_IN_REQUIRED`, `NOT_A_FRIEND` or `PRIVATE`). The owner always has access; app bearer tokens identify the caller like the web session. Friendship is read from Steam (the owner's friend list, otherwise the visitor's own, cached for 10 minutes); if neither is public the visitor is not treated as a friend. Widget images (`/widget/img`) and `/api/profile*` are always available.

### `GET /api/account/tracking/online` · `PUT /api/account/tracking/online`

Online status tracking for the account's Steam ID: `{ "steamId": "7656…", "enabled": false, "available": true }`, where `available` is whether play tracking is on. `PUT` takes `{ "enabled": true, "confirmed": true }` with the same `428` confirmation (`enable_online_tracking` / `disable_online_tracking`) as above. Enabling while play tracking is off answers `409` `{ "error": "tracking_required" }`. Turning it off, or turning play tracking off, deletes the recorded status history.

### `GET /api/account/sessions` · `DELETE /api/account/sessions/{id}`

Where the account is signed in: `[{ "id": 5, "kind": "WEB", "label": "Firefox on Windows", "createdAt": "…", "lastUsedAt": "…", "current": true }]` (`kind` is `WEB` or `APP`). `DELETE` signs one out: `204`, or `404` if it isn't the account's.

### `POST /api/account/logout`

Signs out the caller: revokes the bearer token, or ends the web session and its remember-me cookie. Response `204`.

### `DELETE /api/account?confirmed=true`

Deletes the account, its sign-in methods and sign-ins. For a linked Steam ID it also turns tracking off, deletes the tracking data, un-claims the profile page and revokes older app tokens. `428` without `confirmed=true`, otherwise `204`.

### `DELETE /api/account/identities/{provider}?confirmed=true`

Unlinks a sign-in method (`steam`, `apple`, `google`, `discord`). Profile and tracking data stay with the Steam ID. `409` `{ "error": "last_identity" }` for the only sign-in method, `404` if not linked, `428` without `confirmed=true`.

### Linking Steam

- Web, signed in: open `GET /steam/link`. After Steam it returns to `/account.html?link=linked|conflict|failed`.
- App: `POST /api/account/steam/link-ticket` with `{ "redirect": "steamwidget://linked" }` returns `{ "url": "…/steam/link?ticket=…", "expiresAt": "…" }` (single use, 2 minutes). Open the URL in an auth browser session; it ends at `steamwidget://linked?status=linked|conflict|failed`.

`conflict` means the Steam account belongs to another account that also has another sign-in method. If the other account was created by a Steam sign-in and has nothing else, it is merged into the current one.

### `GET /api/auth/providers`

Lists the configured sign-in methods in display order (Steam first, then the others); the sign-in dialog and the account page are built from it.

```json
{ "providers": [
  { "id": "steam", "label": "Steam", "loginPath": "/steam/login", "linkPath": "/steam/link", "providesSteamId": true, "hint": null },
  { "id": "discord", "label": "Discord", "loginPath": "/discord/login", "linkPath": "/discord/link", "providesSteamId": true, "hint": "Needs your Steam account linked in Discord." }
] }
```

`id` is the lower-case identity provider name (also used in `DELETE /api/account/identities/{id}`). `providesSteamId: false` marks a provider that cannot tell which Steam account someone has; prompts that need one (claim page, friends-only profiles) do not offer it. `hint` is optional helper text.

### Discord

Sign in with Discord is available when the server has `discord.client-id` and `discord.client-secret` configured (otherwise every Discord endpoint returns `404`). See `GET /api/auth/providers` below.

- **Login:** `GET /discord/login` takes the same optional `returnTo`, `next`, `app` and `redirect` parameters as `/steam/login`. The Steam ID comes from the user's **verified** Steam connection in Discord. A Discord account that is not yet known to Steam Widget and has no verified Steam connection is refused: the web ends on `/?login=discord_no_steam`, any other failure on `/?login=failed`. A Discord account that signed in before keeps working even if its Steam connection later changes or is hidden.
- **App login:** `GET /discord/login?app=1&redirect=steamwidget://auth` ends at `steamwidget://auth?code=<one-time-code>` (exchange it at `POST /api/session/token`) or `steamwidget://auth?error=login_failed`.
- **Linking:** web, signed in: `GET /discord/link`, returning to `/account.html?link=discord_linked|discord_conflict|discord_failed`. App: `POST /api/account/discord/link-ticket` with `{ "redirect": "steamwidget://linked" }`, same response and deep link as the Steam ticket. `conflict` means that Discord account or this account already has a Discord identity; accounts are never merged through Discord.

### Web sign-in

`GET /steam/login` also accepts `next=/account.html`, `/playing-stats.html` or `/wrapped.html` to return there afterwards. A successful web sign-in sets the `sw_remember` cookie (HttpOnly, 90 days, rotated on use) that restores the session after it times out; `/steam/logout` revokes it. `GET /api/session/me` now also returns `accountId`.

### `POST /api/push/register`

Registers a device for push notifications (requires sign-in).

```json
{ "expoPushToken": "ExponentPushToken[…]", "platform": "ios" }
```

`platform` is `ios` or `android`. Response `204`; `400` for a malformed token or platform; `401` when signed out. A new device inherits the account's current notification preferences (all off for a first device).

### `DELETE /api/push/register?token=<expoPushToken>`

Unregisters one of the caller's devices. Response `204`, or `404` if it is not theirs.

### `GET /api/push/prefs` · `PUT /api/push/prefs`

Per-account notification opt-ins, applied to every device. All default to `false`.

```json
{ "streakAtRisk": false, "streakMilestone": false, "nowPlaying": false, "wrappedReady": false, "weeklyRecap": false }
```

Scheduled sends (UTC): streak at risk 19:00 daily, streak milestone (7, 14, 30, 50, 100, 200, 365 days) 20:05 daily, weekly recap Sundays 18:00, Wrapped ready on 25 December 17:00. `nowPlaying` is stored but not yet sent.

---

## Notes

- Steam profiles must be public for reliable data.
- ID resolution is handled server-side for endpoints that accept non-64-bit IDs.
- Endpoints return `404` when no data exists for the requested profile/purpose.
