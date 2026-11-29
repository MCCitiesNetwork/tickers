# Review fixes: live checks

The fixes for issues #1 to #16, and what reviewing them turned up, are covered by tests where a
test can reach. This records what was also seen on a running server, and what still has not been.

Server: Paper 26.3, one server (`lobby`), MariaDB 11.7 and Redis 7.4 in Docker, no optional
plugins installed, console only (no players).

## Seen working, 2026-11-25

| Check | Result |
|---|---|
| The server starts with the new build, and all six modules load and initialise | Passed |
| `/ticket reload` twice in a row reloads twice, with no warning | Passed |
| A module whose `config.yml` is broken keeps its old config, and the console says which module and why | Passed (webhooks) |
| The next `/ticket reload` after the file is mended loads it, with no warning | Passed |
| `/ticket stats`, `top`, `mentor list` and `duty list` answer from the console | Passed |
| Redis stopped while the server runs: one warning, and commands keep working | Passed |
| Redis started again: one "reconnected" line, and nothing else logged | Passed |
| A minute and more of the sweep, the 5 second heartbeat and the duty reload, with no error | Passed |
| The server stopped while Redis was down stops at once | Passed, with nobody online |

## Not verified

These need players, a second server, or the optional plugins.

- [ ] **Server switch (#13):** a staff member leading a ticket who switches server is never put on
      hold, however slow the server they left is.
- [ ] **Stopping with players online while Redis is down (#3):** the server does not wait.
- [ ] **Effects after a rejoin (#4):** a staff member who quits and rejoins while a command of
      theirs is still running ends up with the right effects on their new player.
- [ ] **Return (#4 follow-up):** `/ticket return` to another server forgets the return point only
      once they arrive. With the other server refusing transfers, they keep it.
- [ ] **Event order (#8):** closing a ticket shows the close before the points line, every time.
- [ ] **Notifications (#1):** with PlayerNotifications installed, a claim does not stall the
      server, and a ticket claimed at once leaves no new-ticket notification behind.
- [ ] **Ticket chat (#2, #6, #12):** with CarbonChat installed, a message is saved once; someone on
      another server is announced by name; a claim followed at once by a close leaves nobody in
      the ticket chat.
- [ ] **Placeholders (#16):** with PlaceholderAPI installed, the numbers refresh on time and a
      reload changes the timing.
- [ ] **Module reloads with their plugins (#5):** notifications, placeholders and fireworks were
      only seen reloading while inactive. Webhooks was seen reloading for real.

## The review of pull request #17, 2026-11-27

The same server, with the fixes for that review. Console only again.

| Check | Result |
|---|---|
| The server starts, the schema check runs on its own connection, and all six modules load | Passed |
| 38 seconds of sweeps and heartbeats with nothing logged | Passed |
| An ordinary stop disables Tickers and its modules with nothing logged, at once | Passed |
| On a stop, the server disables Tickers *before* it saves its players, so a quit never reaches the plugin for players online at the time | Seen in the log: "Disabling Tickers" comes before "Saving players" |

Checked against the Paper 26.3 server jar, not on a running server:

- An entity's `Invulnerable` flag is saved and loaded with it (`Entity`, the `"Invulnerable"` key).
- A quit fires `PlayerQuitEvent` before the player is saved (`PlayerList.remove`).
- The scheduler runs tasks due on the same tick in the order they were created
  (`CraftScheduler$1` compares the tick, then the creation time in nanoseconds). Two tasks made
  within the same nanosecond reading would have no set order.

### Not verified

- [ ] **Invulnerability across a quit:** a staff member who quits while handling a ticket is not
      invulnerable when they come back after the ticket has finished, and is when it has not.
- [ ] **Invulnerability across a stop:** the same after the server is stopped with them online,
      and after they have lost the staff permission meanwhile.
- [ ] **A transfer just after a start:** `/ticket transfer` to a player who is not staff is
      refused during the first minute after Redis restarts, and a server that restarts alone
      refuses nothing it would not refuse later.
- [ ] **A return whose client never connects:** claiming another ticket within the minute and
      then switching to the old server does not teleport them or cost them the new return point.
- [ ] **A join while Redis is unreachable:** the player reads as on this server within a
      heartbeat of Redis coming back, even when the server they came from has crashed.


## The second review of pull request #17, 2026-11-29

Nothing here was run on a server. The build passes with every test, Docker tests included.

**For the release notes:** staff whom an older version saved as invulnerable carry no note of it,
so the plugin never clears them. They need doing once by hand.

### Not verified

- [ ] **Invulnerability across an ordinary stop:** a staff member online and handling a ticket
      when the server stops loads without invulnerability and without the note, because effects
      are now undone at the start of `onDisable`, before the server saves its players.
- [ ] **A join the database cannot read:** a staff member who joins while the database is down
      loses what the note says the plugin gave them, and gets it back with their next join or
      their next ticket.
- [ ] **A switch of server mid-ticket** gives invulnerability back without saying so again.
- [ ] **A Redis user without `+info`:** one INFO line at the start, and absence is trusted only
      after the first minute.
- [ ] **A quit in a batch Redis refuses part of** is still removed from presence.
- [ ] **The queue page while Redis is down or has just come back** marks owners as unknown, not
      offline.
- [ ] **Ticket chat after a database stall of more than a minute:** the members of a ticket that
      finished during it leave its chat once the database answers, and a player who joined
      during it is put back in theirs.
- [ ] **A webhook post that fails after the module stopped** logs nothing.
- [ ] **The plugin disabled and enabled again while the server runs** (unsupported, but it
  happens): a staff member mid-ticket loses invulnerability on disable and has it back, without
  a message, once the plugin is enabled.
