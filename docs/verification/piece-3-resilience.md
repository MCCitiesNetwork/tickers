# Piece 3 (Resilience): live verification

What was checked on a running Paper 26.3 server, and what still needs a person in game.
Plan: [`docs/superpowers/plans/2026-11-21-resilience.md`](../superpowers/plans/2026-11-21-resilience.md), Task 9.

## Verified on a live server (21 November 2026)

One Paper 26.3 server, with MariaDB 11.7 and Redis 7.4 in Docker, driven from the console. Two
profiles (a staff member "Mod" and a player "Steve") and the tickets were inserted with SQL,
because tickets can only be opened through an in-game dialog. Nobody was online, so both
parties of every ticket counted as away.

| Check | Result |
|---|---|
| The V3 migration applies on top of an existing V2 database | Passed |
| A settings file from before piece 3, with no `hold` or `away-debounce-seconds`, still loads | Passed |
| A messages file from before piece 3 still works: the new messages come from the defaults | Passed |
| `/ticket duty list` with nobody off duty says everyone is on duty | Passed |
| `/ticket duty off Mod soon` says `soon` is not a duration | Passed |
| `/ticket duty off Mod 1h30m` takes Mod off duty, and `duty list` shows them with the time they are due back | Passed |
| `/ticket duty off Mod 10m` while Mod is handling a ticket is refused | Passed |
| `/ticket duty off 30m`, `duty on` and `suspend` from the console say only players can do that | Passed |
| Time off duty that has run out is ended by the sweeper within a few seconds | Passed |
| `/ticket remove Steve` finishes a ticket that is being handled as `REMOVED` and releases its handler | Passed |
| `/ticket remove Steve` with nothing open, and for a name that never joined, each say so | Passed |
| A ticket whose handler is away is still in progress after 8 seconds, and on hold within 25 | Passed |
| The hold names the lead as the one away, with the 600-second grace period | Passed |
| A reminder is recorded about a minute into the hold | Passed |
| When the deadline passes, the ticket is waiting again, with no hold and no handler | Passed |
| With Redis stopped for 40 seconds, a ticket being handled is not put on hold | Passed |
| For the first half minute after Redis comes back, it is still not put on hold | Passed |
| A Redis outage logs one warning and one "reconnected" line, and no errors | Passed |

## Not verified: needs players in game

- [ ] **Handler disconnects:** the handler quits. About 15 seconds later the owner is told the
      ticket is on hold for 10 minutes, and is reminded every minute. The handler rejoins within
      the grace period, both are told it is off hold, and the handler is invulnerable again.
- [ ] **Owner disconnects:** the owner quits and doesn't return. The handler is told, and after
      the grace period is told the ticket went back to the queue. Their effects end.
- [ ] **Place in the queue:** a requeued ticket is back at its original place, ahead of newer ones.
- [ ] **Server switch:** switching servers with `/server` or a transfer never puts a ticket on hold.
- [ ] **Restart:** stopping a server while its player is handling a ticket, then starting it
      again within the grace period, resumes the ticket.
- [ ] **Two servers:** with two servers running, a hold, a reminder and a requeue are each
      announced once. (Covered by tests with two sweepers on one database; not seen live.)
- [ ] **Duty:** after `/ticket duty off 30m` a staff member gets no new-ticket alert or sound.
      With `block-without-staff` on and every staff member off duty, a ticket cannot be opened.
      When the time runs out they are told they are back on duty.
- [ ] **Taken off duty by someone else:** the staff member is told for how long, on whichever
      server they are on.
- [ ] **Suspension:** a staff member's own waiting ticket shows as suspended while they handle
      someone else's, they are told so, and it is waiting again a few seconds after they close.
- [ ] **Suspending by hand:** `/ticket suspend` and `/ticket resume`, and `resume` is refused
      while still handling a ticket.
- [ ] **Status:** `/ticket status` on a held ticket says who is away and how many minutes are left.
- [ ] **Removal while online:** the owner is told their ticket was removed, and a handler on
      another server loses their effects and is told.
