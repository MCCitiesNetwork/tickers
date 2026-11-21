-- Holds, suspensions and staff duty. See the design spec, section 4.

CREATE TABLE IF NOT EXISTS TicketHold (
    ticketId BIGINT NOT NULL PRIMARY KEY,         -- exists exactly while stage = 'ON_HOLD'
    party VARCHAR(8) NOT NULL,                    -- LEAD | OWNER
    startedTime DATETIME NOT NULL,
    deadline DATETIME NOT NULL,
    lastNoticeTime DATETIME NULL,                 -- NULL = no reminder sent yet
    CONSTRAINT fk_ticket_hold_ticket FOREIGN KEY (ticketId) REFERENCES Ticket (id)
);
CREATE INDEX IF NOT EXISTS idx_ticket_hold_deadline ON TicketHold (deadline);

CREATE TABLE IF NOT EXISTS TicketSuspension (
    ticketId BIGINT NOT NULL PRIMARY KEY,         -- exists exactly while stage = 'SUSPENDED'
    mode VARCHAR(8) NOT NULL,                     -- AUTO | MANUAL
    startedTime DATETIME NOT NULL,
    CONSTRAINT fk_ticket_suspension_ticket FOREIGN KEY (ticketId) REFERENCES Ticket (id)
);

CREATE TABLE IF NOT EXISTS StaffDuty (
    staffUuid UUID NOT NULL PRIMARY KEY,          -- a row means off duty
    offUntil DATETIME NOT NULL
);
