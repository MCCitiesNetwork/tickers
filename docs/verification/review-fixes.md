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
