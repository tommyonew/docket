CREATE SEQUENCE declaration_id_seq;

CREATE TABLE declaration (
    id           BIGINT,
    request_id   VARCHAR(64) NOT NULL,              -- the caller can safely send the same request again
    state        VARCHAR(12) NOT NULL,
    version      INT         NOT NULL, -- +1 with every change
    invoice      JSONB       NOT NULL,
    approvals    JSONB       NOT NULL,
    reasons      JSONB,
    assessment   JSONB,
    lrn          VARCHAR(22),
    filed_at     TIMESTAMPTZ,
    mrn          VARCHAR(18),
    accepted_at  TIMESTAMPTZ,
    released_at  TIMESTAMPTZ,
    problems     JSONB
);

CREATE TABLE history (                                     -- one row for each version, never changed
    declaration_id  BIGINT      NOT NULL,
    version         INT         NOT NULL,
    state           VARCHAR(12) NOT NULL,
    actor           VARCHAR(64) NOT NULL,                  -- a person, or 'office'
    at              TIMESTAMPTZ NOT NULL
);

CREATE TABLE send_order (
    lrn            VARCHAR(22),
    body           JSONB       NOT NULL,                   -- exactly what is sent, every time
    status         VARCHAR(12) NOT NULL,
    first_sent_at  TIMESTAMPTZ,                            -- set before the first call, not after it
    attempts       INT         NOT NULL,
    next_try_at    TIMESTAMPTZ NOT NULL,
    leased_until   TIMESTAMPTZ,
    last_problem   TEXT
);
CREATE INDEX send_order_due ON send_order (next_try_at) WHERE status = 'WAITING';

CREATE TABLE notice (
    notice_id    VARCHAR(40),                  -- given by the office, so a copy is refused here
    seq          BIGINT      NOT NULL,
    lrn          VARCHAR(22) NOT NULL,
    body         JSONB       NOT NULL,
    status       VARCHAR(12) NOT NULL,
    why          TEXT,
    received_at  TIMESTAMPTZ NOT NULL
);
CREATE INDEX notice_waiting ON notice (lrn, seq) WHERE status = 'WAITING';

CREATE TABLE notice_cursor (
    id        INT   ,
    last_seq  BIGINT NOT NULL
);
INSERT INTO notice_cursor VALUES (1, 0);
