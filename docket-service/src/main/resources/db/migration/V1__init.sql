CREATE SEQUENCE declaration_id_seq;

CREATE TABLE declaration (
    id           BIGINT PRIMARY KEY CHECK (id BETWEEN 1 AND 999999999999),
    request_id   VARCHAR(64) NOT NULL UNIQUE,              -- the caller can safely send the same request again
    state        VARCHAR(12) NOT NULL CHECK (state IN
                 ('DRAFT', 'NEEDS_BROKER', 'READY', 'FILING', 'ACCEPTED', 'RELEASED', 'REFUSED')),
    version      INT         NOT NULL CHECK (version > 0), -- +1 with every change
    invoice      JSONB       NOT NULL,
    approvals    JSONB       NOT NULL,
    reasons      JSONB,
    assessment   JSONB,
    lrn          VARCHAR(22) UNIQUE,
    filed_at     TIMESTAMPTZ,
    mrn          VARCHAR(18) UNIQUE,
    accepted_at  TIMESTAMPTZ,
    released_at  TIMESTAMPTZ,
    problems     JSONB,
    CHECK ((reasons     IS NOT NULL) = (state = 'NEEDS_BROKER')),
    CHECK ((assessment  IS NOT NULL) = (state IN ('READY', 'FILING', 'ACCEPTED', 'RELEASED', 'REFUSED'))),
    CHECK ((lrn         IS NOT NULL) = (state IN ('FILING', 'ACCEPTED', 'RELEASED', 'REFUSED'))),
    CHECK ((filed_at    IS NOT NULL) = (lrn IS NOT NULL)),
    CHECK ((mrn         IS NOT NULL) = (state IN ('ACCEPTED', 'RELEASED'))),
    CHECK ((accepted_at IS NOT NULL) = (mrn IS NOT NULL)),
    CHECK ((released_at IS NOT NULL) = (state = 'RELEASED')),
    CHECK ((problems    IS NOT NULL) = (state = 'REFUSED'))
);

CREATE TABLE history (                                     -- one row for each version, never changed
    declaration_id  BIGINT      NOT NULL REFERENCES declaration (id),
    version         INT         NOT NULL,
    state           VARCHAR(12) NOT NULL,
    actor           VARCHAR(64) NOT NULL,                  -- a person, or 'office'
    at              TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (declaration_id, version)
);

CREATE TABLE send_order (
    lrn            VARCHAR(22) PRIMARY KEY REFERENCES declaration (lrn),
    body           JSONB       NOT NULL,                   -- exactly what is sent, every time
    status         VARCHAR(12) NOT NULL CHECK (status IN ('WAITING', 'RECEIVED', 'WITH_PERSON')),
    first_sent_at  TIMESTAMPTZ,                            -- set before the first call, not after it
    attempts       INT         NOT NULL CHECK (attempts >= 0),
    next_try_at    TIMESTAMPTZ NOT NULL,
    leased_until   TIMESTAMPTZ,
    last_problem   TEXT
);
CREATE INDEX send_order_due ON send_order (next_try_at) WHERE status = 'WAITING';

CREATE TABLE notice (
    notice_id    VARCHAR(40) PRIMARY KEY,                  -- given by the office, so a copy is refused here
    seq          BIGINT      NOT NULL,
    lrn          VARCHAR(22) NOT NULL,
    body         JSONB       NOT NULL,
    status       VARCHAR(12) NOT NULL CHECK (status IN ('WAITING', 'APPLIED', 'REPEATED', 'CONFLICT')),
    why          TEXT,
    received_at  TIMESTAMPTZ NOT NULL
);
CREATE INDEX notice_waiting ON notice (lrn, seq) WHERE status = 'WAITING';

CREATE TABLE notice_cursor (
    id        INT    PRIMARY KEY CHECK (id = 1),
    last_seq  BIGINT NOT NULL CHECK (last_seq >= 0)
);
INSERT INTO notice_cursor VALUES (1, 0);
