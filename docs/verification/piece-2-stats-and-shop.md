# Piece 2 (Stats and Shop): live verification

What was checked on a running Paper 26.3 server, and what still needs a person in game.
Plan: [`docs/superpowers/plans/2026-11-21-stats-and-shop.md`](../superpowers/plans/2026-11-21-stats-and-shop.md), Task 7.

## Verified on a live server (21 November 2026)

One Paper 26.3 server, with MariaDB 11.7 and Redis 7.4 in Docker, driven from the console. A staff
profile and two finished tickets (one resolved, one rejected) were inserted with SQL, because
tickets can only be opened through an in-game dialog.

| Check | Result |
|---|---|
| The V2 migration applies on top of an existing V1 database | Passed |
| `/ticket stats` shows waiting, being handled, finished today and all-time, and nothing about ratings | Passed |
| `/ticket stats Mod` shows resolved 1, rejected 1, total 2 | Passed |
| `/ticket stats Nobody` says the player has never joined | Passed |
| `/ticket top` ranks staff by total | Passed |
| `/ticket history` from the console lists finished tickets with their outcome and who finished them | Passed |
| `/ticket points Mod` shows the balance | Passed |
| `/ticket points add Mod 5 welcome bonus` adds points | Passed |
| `/ticket points remove Mod 9 …` is refused, with the balance shown | Passed |
| `/ticket points log Mod` shows the adjustment, made by "the console", with its note | Passed |
| `/ticket points purchases` shows an empty purchase log | Passed |
| `/ticket reset Mod` from the console asks for `confirm` | Passed |
| `/ticket reset Mod confirm` zeroes the stats | Passed |
| `/ticket shop` from the console says only players can do that | Passed |
| The old command names (`hpstats` and so on) do not exist | Passed |

**A bug this run found:** times were stored in each server's own time zone, so servers in
different zones would have disagreed about cooldowns and grace periods. Every time is now stored
in UTC. `TimeZoneTest` covers it; it hasn't been rechecked on a live server.

## Verified in production (1 December 2026)

- [x] **Closing:** closing a ticket tells the owner it was resolved, and the owner is asked nothing.
- [x] **Points for resolving:** the handler sees `+1 points`, and `/ticket points` goes up by 1.
- [x] **Points for rejecting:** rejecting a ticket gives the staff member who rejected it `+1 points`.
- [x] **Your own stats:** `/ticket stats` adds your own resolved and rejected counts when you're staff.
- [x] **The history dialog:** it pages, and clicking a ticket shows its details and how it ended.
- [x] **`/ticket shop`:**
  - The dialog lists the rewards, and rewards you can't afford are shown in red.
  - Buying the cookie reward asks for confirmation, then gives 16 cookies.
  - Buying with too few points says how many more are needed.
- [x] **Shop off:** setting `enabled: false` in `shop.yml` and reloading removes `/ticket shop` and `/ticket points` from tab completion.
- [x] **Reset in game:** `/ticket reset <name>` opens a confirmation dialog. Afterwards their stats are 0, while `history` and `points` are unchanged.
