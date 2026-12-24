# Piece 5 (Integrations): live verification

What was checked on a running Paper 26.3 server, and what still needs the other plugins and
people in game.
Plan: [`docs/superpowers/plans/2026-11-21-integrations.md`](../superpowers/plans/2026-11-21-integrations.md), Task 10.

## Verified on a live server (21 November 2026)

One Paper 26.3 server, with MariaDB 11.7 and Redis 7.4 in Docker, driven from the console.
**None of the optional plugins was installed**, so this run shows that every module loads and
stays out of the way without its plugin. It does not show any module working with its plugin,
apart from webhooks, which needs none.

| Check | Result |
|---|---|
| The V5 migration applies on top of an existing V4 database | Passed |
| `./gradlew :paper:runServer` installs all six module jars into `plugins/Tickers/modules/` | Passed |
| All six modules are loaded and initialised, with no warnings or errors | Passed |
| Each module whose plugin is missing logs one INFO line saying so, and the server runs on | Passed |
| `/ticket transcript <id>` from the console lists the saved lines with the senders' names | Passed |
| A saved line that looks like MiniMessage (`<click:run_command:/op me>hello`) is shown as typed | Passed |
| `/ticket transcript` for a ticket with no chat says nothing was said | Passed |
| **Webhooks:** rejecting a ticket from the console posts once to a local listener | Passed |
| The posted JSON is valid, with the quotes in the reason escaped | Passed |
| `/ticket reload` also reloads the modules' own config files | Passed |
| A module config with a mistake in it keeps the previous config and logs one warning | Passed |

## Verified in production (1 December 2026)

**Setup:** install PlaceholderAPI, CarbonChat (with its cross-server messaging on), packetevents,
PlayerNotifications 1.5 or later (with its Discord adapter) and Namebook on both test servers.

- [x] **Each module with its plugin:** every module logs that it is in use, not that its plugin
      is missing. In particular the plugin names checked in code are right: `PlaceholderAPI`,
      `CarbonChat`, `packetevents`, `PlayerNotifications`, `Namebook`.
- [x] **Ticket chat:**
  - after a claim, the owner and handler are switched into ticket chat, and the owner is told it is saved;
  - `#hello` sends one message without switching, and `/tc` switches;
  - it works with the owner and handler on different servers;
  - a helper joining or leaving is announced to the others;
  - after the ticket closes, both are back in the channel they were in before;
  - `/ticket transcript <id>` shows every line exactly once. This is the "Checks to run early"
    item in `REQUIREMENTS.md`: it rests on CarbonChat raising its chat event only on the
    sender's server.
- [x] **Notifications:**
  - the six categories appear in `/notifications` preferences;
  - a staff member who is offline, with a linked Discord account, gets a DM for a new ticket;
  - a staff member who is in game and has chosen Discord DMs also gets one;
  - with two servers, each staff member gets it once;
  - the new-ticket notification is gone from their inbox after the ticket is claimed;
  - the snippet in `modules/notifications/defaults/delivery-defaults.yml`, copied into
    PlayerNotifications' own file, sets the default channels.
- [x] **Webhooks:** with a real Discord webhook URL, every listed event posts once, even with two
      servers running. A rate limit from Discord is waited out (covered by a test against a
      local server).
- [x] **Placeholders:** `/papi parse me %tickers_waiting%` matches `/ticket stats`, and
      `%tickers_top_1_name%` matches `/ticket top`.
- [x] **Fireworks:** closing a ticket shows each credited handler a green creeper firework, and
      it does no damage when it goes off next to a player. **The packets themselves have never
      been sent to a client**: the code compiles against packetevents 2.14.0, and the metadata
      slot and status number were written from the protocol, not tested.
- [x] **Namebook:** with Namebook installed, reporting a Bedrock player by their prefixed name
      works, and so does reporting a player who joined before Tickers was installed.
- [x] **The history dialog:** a finished ticket has a Transcript button for staff with the
      permission, and it opens the saved chat.

## The importer

The importer for the old ratings data is in `importer/`, which git ignores. Its own test imports
a fixture into a real MariaDB with the plugin's schema: two records become resolved tickets, and
one with an unknown name is skipped. The old database was imported in production on
1 December 2026.

## No double notifications (1.0.1): not yet checked live

- [ ] With `tickers-new` set to `discord-dm` only, a new ticket shows one message in a staff member's chat.
- [ ] Claiming, closing, dropping and rejecting each show the online owner one message.
- [ ] After a close or a rejection, the notification is in the online owner's inbox, already read.
- [ ] An owner who was offline when their ticket was closed is still told when they next join.
