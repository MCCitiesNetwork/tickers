CREATE TABLE IF NOT EXISTS Mentorship (
    mentorUuid UUID NOT NULL,
    menteeUuid UUID NOT NULL,
    createdByUuid UUID NULL,                      -- NULL = console
    createdTime DATETIME NOT NULL,
    PRIMARY KEY (mentorUuid, menteeUuid)
);

CREATE TABLE IF NOT EXISTS ReturnPoint (
    staffUuid UUID NOT NULL PRIMARY KEY,
    server VARCHAR(64) NOT NULL,
    worldName VARCHAR(64) NOT NULL,
    x DOUBLE NOT NULL, y DOUBLE NOT NULL, z DOUBLE NOT NULL,
    yaw FLOAT NOT NULL, pitch FLOAT NOT NULL,
    createdTime DATETIME NOT NULL
);
