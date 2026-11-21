CREATE TABLE IF NOT EXISTS TranscriptLine (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    ticketId BIGINT NOT NULL,
    senderUuid UUID NOT NULL,
    message TEXT NOT NULL,                        -- plain text, never MiniMessage
    sentTime DATETIME NOT NULL,
    CONSTRAINT fk_transcript_line_ticket FOREIGN KEY (ticketId) REFERENCES Ticket (id)
);
CREATE INDEX IF NOT EXISTS idx_transcript_ticket ON TranscriptLine (ticketId, id);

CREATE TABLE IF NOT EXISTS ChatReturn (
    playerUuid UUID NOT NULL PRIMARY KEY,
    previousChannel VARCHAR(128) NOT NULL
);
