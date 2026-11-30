# Piece 4 (Collaboration): live verification

What was checked on a running Paper 26.3 server, and what still needs people in game.
Plan: [`docs/superpowers/plans/2026-11-21-collaboration.md`](../superpowers/plans/2026-11-21-collaboration.md), Task 8.

## Verified on a live server (21 November 2026)

One Paper 26.3 server, with MariaDB 11.7 and Redis 7.4 in Docker, driven from the console.
Almost everything in this piece needs two staff members online, and most of it needs two
servers, so little could be checked this way.

| Check | Result |
|---|---|
| The V4 migration applies on top of an existing V3 database | Passed |
| `tiers.yml` is created in the plugin folder on first start | Passed |
| `/ticket mentor list` with none set up says so | Passed |
| `/ticket mentor add Mod Steve` adds it, and a second time says it already exists | Passed |
| `/ticket mentor add Mod Mod` says nobody mentors themselves | Passed |
| `/ticket mentor add` with a name that never joined says so | Passed |
| `/ticket mentor remove Mod Steve` removes it, and a second time says there is none | Passed |
| `transfer`, `escalate`, `join` and `return` from the console say only players can do that | Passed |
| The server starts and stops with no errors logged | Passed |

## Verified in production (1 December 2026)

**Before checking:** set `accepts-transfers=true` in both test servers' `server.properties`, and
list both servers in each one's `network.yml`.

- [x] **Claim across servers:** claiming a ticket whose owner is on `survival`, while standing on
      `lobby`, sends the staff member to `survival` and teleports them to the owner.
      Invulnerability is on.
- [x] **Transfer packets:** `Player#transfer` reaches the other server. This is the one thing in
      this piece no test can cover.
- [x] **Return:** closing the ticket shows a clickable **[Return]**. Clicking it takes them back
      to `lobby`, at the place and facing they started from. They are not moved back on their own.
- [x] **Return on one server:** the same, when the owner was on the same server.
- [x] **Transfer:** `/ticket transfer <staff>` tells the owner the new handler, tells the new
      handler, and gives them invulnerability and takes them to the owner. The old handler's
      effects end and they are offered Return.
- [x] **Refused transfers:** to someone offline, off duty, already handling a ticket, the owner,
      or not staff, each gives its own reason.
- [x] **Mentor dialog:** `/ticket mentor` with no arguments opens a dialog listing every
      mentorship. Typing two names and clicking Add adds one, and clicking a row removes it; each
      time the reply appears in chat and the dialog reopens with the change. Leaving a box empty,
      an unknown name and the same name twice each give their own message.
- [x] **Helpers:** after `mentor add A B`, A can `/ticket join` the owner of B's ticket, and a
      stranger cannot. The owner and B are told. A is invulnerable, and can use `tp` and `info`.
      `info` lists A as a helper.
- [x] **Leaving and finishing:** `/ticket leave` ends A's effects. If B closes the ticket while
      A is still helping, A is told and their effects end, on whichever server A is on.
- [x] **Escalation:** `/ticket escalate` by a helper-tier staff member lists only moderators who
      are online, on duty and not handling a ticket. Choosing one hands the ticket over, and the
      owner is told who has it and their tier.
- [x] **Nobody to escalate to:** with no moderator free, the handler is told.
- [x] **Tiers:** a staff member holding two tier permissions is in the higher one. Operators are
      in no tier unless given the permission.
- [x] **No accidental holds:** switching servers through a transfer never puts the ticket on hold.
- [x] **Own ticket:** a staff member's own waiting ticket is suspended when they are handed a
      ticket or join one, and waits again once they are free.
