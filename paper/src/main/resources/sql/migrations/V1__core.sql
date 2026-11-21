-- Core schema. See docs/superpowers/specs/2026-11-19-tickets-design.md, section 4.

CREATE TABLE IF NOT EXISTS Ticket (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    type VARCHAR(64) NOT NULL,                    -- TicketType.id(): 'help' or 'report'
    category VARCHAR(64) NOT NULL,
    ownerUuid UUID NOT NULL,
    description TEXT NOT NULL,
    originServer VARCHAR(64) NOT NULL,
    openedTime DATETIME NOT NULL,
    limitKey VARCHAR(255) NULL,                   -- from TicketType.limitKey(); NULL = this ticket has no limit
    stage VARCHAR(24) NOT NULL,                   -- WAITING | SUSPENDED | IN_PROGRESS | ON_HOLD | AWAITING_FEEDBACK | FINISHED
    activeLimitKey VARCHAR(255) AS (IF(stage <> 'FINISHED', limitKey, NULL)) PERSISTENT,
    UNIQUE KEY idx_ticket_active_limit (activeLimitKey)
);
CREATE INDEX IF NOT EXISTS idx_ticket_stage_opened ON Ticket (stage, openedTime, id);
CREATE INDEX IF NOT EXISTS idx_ticket_owner_type ON Ticket (ownerUuid, type, stage);

CREATE TABLE IF NOT EXISTS TicketReport (
    ticketId BIGINT NOT NULL PRIMARY KEY,         -- details of the built-in 'report' type
    reportedUuid UUID NOT NULL,
    CONSTRAINT fk_ticket_report_ticket FOREIGN KEY (ticketId) REFERENCES Ticket (id)
);
CREATE INDEX IF NOT EXISTS idx_ticket_report_reported ON TicketReport (reportedUuid);

CREATE TABLE IF NOT EXISTS TicketHandler (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    ticketId BIGINT NOT NULL,
    staffUuid UUID NOT NULL,
    role VARCHAR(16) NOT NULL,                    -- LEAD | HELPER (HELPER from piece 4)
    joinedTime DATETIME NOT NULL,
    leftTime DATETIME NULL,                       -- NULL = still working on it
    activeLeadStaff UUID AS (IF(role = 'LEAD' AND leftTime IS NULL, staffUuid, NULL)) PERSISTENT,
    activeLeadTicket BIGINT AS (IF(role = 'LEAD' AND leftTime IS NULL, ticketId, NULL)) PERSISTENT,
    activeMemberTicket BIGINT AS (IF(leftTime IS NULL, ticketId, NULL)) PERSISTENT,
    activeMemberStaff UUID AS (IF(leftTime IS NULL, staffUuid, NULL)) PERSISTENT,
    UNIQUE KEY idx_ticket_handler_active_lead_staff (activeLeadStaff),
    UNIQUE KEY idx_ticket_handler_active_lead_ticket (activeLeadTicket),
    UNIQUE KEY idx_ticket_handler_active_member (activeMemberTicket, activeMemberStaff),
    CONSTRAINT fk_ticket_handler_ticket FOREIGN KEY (ticketId) REFERENCES Ticket (id)
);
CREATE INDEX IF NOT EXISTS idx_ticket_handler_ticket ON TicketHandler (ticketId, joinedTime);
CREATE INDEX IF NOT EXISTS idx_ticket_handler_staff ON TicketHandler (staffUuid, leftTime);

CREATE TABLE IF NOT EXISTS TicketResolution (
    ticketId BIGINT NOT NULL PRIMARY KEY,
    outcome VARCHAR(24) NOT NULL,                 -- RATED_UP | RATED_DOWN | UNRATED | CANCELLED | REJECTED | DROPPED | REMOVED
    finishedTime DATETIME NOT NULL,
    finishedByUuid UUID NULL,                     -- NULL = console or the system
    rejectReason TEXT NULL,                       -- set exactly when outcome = 'REJECTED'
    CONSTRAINT fk_ticket_resolution_ticket FOREIGN KEY (ticketId) REFERENCES Ticket (id),
    CONSTRAINT chk_ticket_resolution_reason CHECK ((outcome = 'REJECTED') = (rejectReason IS NOT NULL))
);
CREATE INDEX IF NOT EXISTS idx_ticket_resolution_finished ON TicketResolution (finishedTime);

CREATE TABLE IF NOT EXISTS Cooldown (
    playerUuid UUID NOT NULL,
    kind VARCHAR(64) NOT NULL,                    -- the ticket type id
    expiresTime DATETIME NOT NULL,
    PRIMARY KEY (playerUuid, kind)
);

CREATE TABLE IF NOT EXISTS PlayerProfile (
    playerUuid UUID NOT NULL PRIMARY KEY,
    name VARCHAR(16) NOT NULL,
    nameLower VARCHAR(16) NOT NULL,
    lastServer VARCHAR(64) NOT NULL,
    lastSeenTime DATETIME NOT NULL,
    isStaff BOOLEAN NOT NULL,
    staffTier VARCHAR(64) NULL                    -- NULL = staff with no tier, or not staff
);
CREATE INDEX IF NOT EXISTS idx_player_profile_name_lower ON PlayerProfile (nameLower);
CREATE INDEX IF NOT EXISTS idx_player_profile_staff ON PlayerProfile (isStaff, lastServer);
