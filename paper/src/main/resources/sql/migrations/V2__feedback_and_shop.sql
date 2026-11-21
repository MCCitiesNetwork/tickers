-- Feedback, credits, stats resets and the shop. See the design spec, section 4.

CREATE TABLE IF NOT EXISTS TicketFeedback (
    ticketId BIGINT NOT NULL PRIMARY KEY,         -- exists while stage = 'AWAITING_FEEDBACK', kept after
    closedTime DATETIME NOT NULL,
    closedByUuid UUID NOT NULL,
    lastPromptTime DATETIME NULL,                 -- NULL = not prompted yet
    CONSTRAINT fk_ticket_feedback_ticket FOREIGN KEY (ticketId) REFERENCES Ticket (id)
);

CREATE TABLE IF NOT EXISTS TicketCredit (
    ticketId BIGINT NOT NULL,
    staffUuid UUID NOT NULL,
    role VARCHAR(16) NOT NULL,                    -- LEAD | HELPER | PRIOR_LEAD
    rating VARCHAR(8) NULL,                       -- UP | DOWN | NULL = unrated or dismissed
    ratedTime DATETIME NULL,
    PRIMARY KEY (ticketId, staffUuid),
    CONSTRAINT fk_ticket_credit_ticket FOREIGN KEY (ticketId) REFERENCES Ticket (id)
);
CREATE INDEX IF NOT EXISTS idx_ticket_credit_staff ON TicketCredit (staffUuid, ratedTime);

CREATE TABLE IF NOT EXISTS StatsReset (
    staffUuid UUID NOT NULL PRIMARY KEY,
    resetTime DATETIME NOT NULL,
    resetByUuid UUID NULL                         -- NULL = console
);

CREATE TABLE IF NOT EXISTS ShopBalance (
    staffUuid UUID NOT NULL PRIMARY KEY,
    points BIGINT NOT NULL,
    CONSTRAINT chk_shop_balance_points CHECK (points >= 0)
);

CREATE TABLE IF NOT EXISTS PointLedger (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    staffUuid UUID NOT NULL,
    delta BIGINT NOT NULL,
    kind VARCHAR(16) NOT NULL,                    -- EARN_CLOSE | EARN_RATING | PURCHASE | ADJUST
    ticketId BIGINT NULL,                         -- set for EARN_*
    rewardId VARCHAR(64) NULL,                    -- set for PURCHASE
    actorUuid UUID NULL,                          -- set for ADJUST; NULL = console
    note TEXT NULL,                               -- set for ADJUST
    createdTime DATETIME NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_point_ledger_staff ON PointLedger (staffUuid, createdTime);
