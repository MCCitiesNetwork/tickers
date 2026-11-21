# Piece 1 (Core): live verification

What was checked on a running Paper 26.3 server, and what still needs a person in game.
Plan: [`docs/superpowers/plans/2026-11-21-core.md`](../superpowers/plans/2026-11-21-core.md), Task 17.

## Verified on a live server (21 November 2026)

One Paper 26.3 server, with MariaDB 11.7 and Redis 7.4 in Docker, driven from the console.

| Check | Result |
|---|---|
| The plugin loads and enables with no errors | Passed |
| The V1 migration applies, and `tickers_schema_version` is created | Passed |
| `/ticket about` and `/ticket help` print their text | Passed |
| `/tickets stats` works through the alias, from the console | Passed |
| `/ticket list` from the console prints the queue as chat | Passed, with an empty queue |
| A player-only command from the console says "Only players can do that." | Passed |
| `/ticket reject <player>` from the console asks for a reason | Passed |
| `/ticket reject Nobody spam` says the player has never joined | Passed |
| `/ticket reload` reloads | Passed |
| There is no `/ticket create` | Passed: "Incorrect argument for command" |
| With Redis stopped, tickets keep working and a warning is logged | Passed. This found a bug: the warning was logged twice. It's fixed, and not yet rechecked on a live server. |
| The claim race under real MariaDB isolation | Found later by a repeated test: a lost race threw an error, when it should have matched no rows. Fixed by running transactions at READ COMMITTED. |
| The shaded jar bundles only relocated libraries | Passed |

## Not verified: needs a player in game

These need a Minecraft client, so they could not be run unattended.

- [ ] **The help menu:** `/ticket` opens it as in the mockup, with two columns, the colours and the tooltips. Close and Escape both work. Each self-help button runs its action.
- [ ] **Opening a ticket:**
  - "Question" opens the details form.
  - Submitting gives the confirmation with "#1 in the queue".
  - A second submit says "already have a ticket that is waiting".
  - After cancelling, the cooldown message shows the seconds left.
- [ ] **A refused form:** a form refused for a missing description reopens with what was typed.
- [ ] **Reports:** they reject your own name, and an unknown name gets "has not joined this network". A report about a player who is online sends that player nothing.
- [ ] **The queue dialog:** the rows, their tooltips and the paging. The ticket view shows Claim and Reject.
- [ ] **The reject dialog:** it lists the four preset reasons, and a custom reason works. The owner sees the reason.
- [ ] **Claim effects:**
  - `/ticket next` claims and turns invulnerability on.
  - `/ticket tp` teleports to the owner on the same server.
  - `/ticket fly`, then `/ticket close`, turns system-granted flight off.
  - Flight from creative mode stays on.
- [ ] **The new-ticket sound** plays for staff.
- [ ] **The join notice:** staff are told how many tickets are waiting when they join.

## Not verified: needs two servers and players

- [ ] **Alerts across servers:** a staff account on `survival` gets the alert and sound for a ticket opened on `lobby`. Owners show the green or grey online dot on both servers.
- [ ] **Claim races:** two staff clicking **Claim** on the same ticket from different servers: one is claimed, the other gets "already claimed". The automated tests cover this race against the database.
- [ ] **Claiming across servers:** when a staff member claims a ticket whose owner is on the other server, they're told which server.
- [ ] **Redis recovery:** after Redis restarts, alerts across servers resume without a server restart, and "Reconnected to Redis" is logged once.

## Setup for the checks above

See "Running two test servers" in `CLAUDE.md`.
