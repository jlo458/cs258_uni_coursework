-- schema.sql: tables, constraints and business-rule triggers for the gig system.
-- BR-1 to BR-7, BR-9 and BR-10 are enforced by check_gig_rules (deferred triggers);
-- BR-8 and one-name-per-email by a ticket trigger.

-- Drop in reverse dependency order so ./run.sh reset always starts clean
DROP TABLE IF EXISTS ticket CASCADE;
DROP TABLE IF EXISTS gig_ticket CASCADE;
DROP TABLE IF EXISTS act_gig CASCADE;
DROP TABLE IF EXISTS gig CASCADE;
DROP TABLE IF EXISTS venue CASCADE;
DROP TABLE IF EXISTS act CASCADE;
DROP VIEW IF EXISTS gig_span CASCADE;

CREATE TABLE act (
    actid       SERIAL PRIMARY KEY,
    actname     VARCHAR(100) NOT NULL UNIQUE,
    genre       VARCHAR(10)  NOT NULL,
    standardfee INTEGER      NOT NULL CHECK (standardfee >= 0)
);

CREATE TABLE venue (
    venueid   SERIAL PRIMARY KEY,
    venuename VARCHAR(100) NOT NULL UNIQUE,
    hirecost  INTEGER      NOT NULL CHECK (hirecost >= 0),
    capacity  INTEGER      NOT NULL CHECK (capacity > 0)
);

CREATE TABLE gig (
    gigid       SERIAL PRIMARY KEY,
    venueid     INTEGER      NOT NULL REFERENCES venue(venueid),
    gigtitle    VARCHAR(100) NOT NULL,
    gigdatetime TIMESTAMP    NOT NULL,
    gigstatus   VARCHAR(1)   NOT NULL CHECK (gigstatus IN ('C', 'G'))
);

-- An act may perform several times in one gig, so ontime is part of the key
CREATE TABLE act_gig (
    actid      INTEGER   NOT NULL REFERENCES act(actid),
    gigid      INTEGER   NOT NULL REFERENCES gig(gigid),
    actgigfee  INTEGER   NOT NULL CHECK (actgigfee >= 0),
    ontime     TIMESTAMP NOT NULL,
    duration   INTEGER   NOT NULL CHECK (duration BETWEEN 15 AND 90),  -- BR-5
    PRIMARY KEY (actid, gigid, ontime)
);

CREATE TABLE gig_ticket (
    gigid     INTEGER    NOT NULL REFERENCES gig(gigid),
    pricetype VARCHAR(2) NOT NULL,
    price     INTEGER    NOT NULL CHECK (price >= 0),
    PRIMARY KEY (gigid, pricetype),
    CHECK (pricetype <> 'A' OR price > 0)   -- adult tickets are never free
);

CREATE TABLE ticket (
    ticketid      SERIAL PRIMARY KEY,
    gigid         INTEGER      NOT NULL,
    pricetype     VARCHAR(2)   NOT NULL,
    cost          INTEGER      NOT NULL CHECK (cost >= 0),
    customername  VARCHAR(100) NOT NULL,
    customeremail VARCHAR(100) NOT NULL,
    -- A ticket can only exist for a price type that the gig actually offers
    FOREIGN KEY (gigid, pricetype) REFERENCES gig_ticket(gigid, pricetype)
); 


-- Helper view: start/end of each gig's line-up (used by BR-6)
CREATE VIEW gig_span AS
SELECT g.gigid, g.venueid, g.gigstatus,
       MIN(ag.ontime) AS start_time,
       MAX(ag.ontime + ag.duration * INTERVAL '1 minute') AS end_time
FROM gig g JOIN act_gig ag ON ag.gigid = g.gigid
GROUP BY g.gigid;

-- Validates every line-up rule for one gig (BR-1,2,3,4,5,6,7,9,10)
CREATE OR REPLACE FUNCTION check_gig_rules(p_gigid INTEGER) RETURNS VOID AS $$
DECLARE
    g        gig%ROWTYPE;
    first_on TIMESTAMP;
    last_off TIMESTAMP;
BEGIN
    SELECT * INTO g FROM gig WHERE gigid = p_gigid;
    IF NOT FOUND THEN RETURN; END IF;

    -- Cancelled gigs are exempt from the line-up rules (and from BR-3/BR-6)
    IF g.gigstatus = 'C' THEN RETURN; END IF;

    SELECT MIN(ontime), MAX(ontime + duration * INTERVAL '1 minute')
      INTO first_on, last_off FROM act_gig WHERE gigid = p_gigid;
    IF first_on IS NULL THEN RETURN; END IF;   -- no line-up (yet)

    -- BR-4: an act gets one fee per gig, so every row for it must agree
    IF EXISTS (SELECT 1 FROM act_gig WHERE gigid = p_gigid
               GROUP BY actid HAVING COUNT(DISTINCT actgigfee) > 1) THEN
        RAISE EXCEPTION 'BR-4: act has differing fees in gig %', p_gigid;
    END IF;

    -- BR-1: no two performances overlap
    IF EXISTS (SELECT 1 FROM act_gig a JOIN act_gig b
                 ON a.gigid = b.gigid AND (a.actid, a.ontime) <> (b.actid, b.ontime)
               WHERE a.gigid = p_gigid
                 AND a.ontime < b.ontime + b.duration * INTERVAL '1 minute'
                 AND b.ontime < a.ontime + a.duration * INTERVAL '1 minute') THEN
        RAISE EXCEPTION 'BR-1: overlapping performances in gig %', p_gigid;
    END IF;

    -- BR-2 / BR-5: compare each performance with the one before it
    IF EXISTS (
        SELECT 1 FROM (
            SELECT actid, ontime,
                   LAG(actid) OVER w AS prev_act,
                   LAG(ontime + duration * INTERVAL '1 minute') OVER w AS prev_off
            FROM act_gig WHERE gigid = p_gigid
            WINDOW w AS (ORDER BY ontime)) p
        WHERE (ontime > prev_off AND (ontime - prev_off < INTERVAL '15 minutes'
                                   OR ontime - prev_off > INTERVAL '30 minutes'))  -- BR-2
           OR (ontime = prev_off AND actid = prev_act)                              -- BR-5
    ) THEN
        RAISE EXCEPTION 'BR-2/BR-5: bad interval or repeated act in gig %', p_gigid;
    END IF;

    -- BR-7: first performance starts at the gig start
    IF first_on <> g.gigdatetime THEN
        RAISE EXCEPTION 'BR-7: first act must start at gigdatetime (gig %)', p_gigid;
    END IF;

    -- BR-9: gig lasts at least 60 minutes
    IF last_off < g.gigdatetime + INTERVAL '60 minutes' THEN
        RAISE EXCEPTION 'BR-9: gig % is shorter than 60 minutes', p_gigid;
    END IF;

    -- BR-10: start 09:00-23:59, finish by 01:00 (23:00 if Rock/Pop involved)
    IF g.gigdatetime::time < TIME '09:00' OR g.gigdatetime::time > TIME '23:59'
       OR last_off > date_trunc('day', g.gigdatetime) + INTERVAL '25 hours' THEN
        RAISE EXCEPTION 'BR-10: gig % outside permitted hours', p_gigid;
    END IF;
    IF last_off > date_trunc('day', g.gigdatetime) + INTERVAL '23 hours'
       AND EXISTS (SELECT 1 FROM act_gig ag JOIN act a ON a.actid = ag.actid
                   WHERE ag.gigid = p_gigid AND a.genre IN ('Rock', 'Pop')) THEN
        RAISE EXCEPTION 'BR-10: Rock/Pop gig % must finish by 23:00', p_gigid;
    END IF;

    -- BR-3 and BR-6 ignore cancelled gigs
    IF g.gigstatus = 'G' THEN
        -- BR-6: 180 minutes between gigs at the same venue
        IF EXISTS (SELECT 1 FROM gig_span o
                   WHERE o.venueid = g.venueid AND o.gigid <> p_gigid AND o.gigstatus = 'G'
                     AND first_on < o.end_time   + INTERVAL '180 minutes'
                     AND o.start_time < last_off + INTERVAL '180 minutes') THEN
            RAISE EXCEPTION 'BR-6: venue turnaround too short for gig %', p_gigid;
        END IF;

        -- BR-3: an act needs 60 minutes between performances in different gigs
        IF EXISTS (SELECT 1 FROM act_gig p
                   JOIN act_gig q ON q.actid = p.actid AND q.gigid <> p.gigid
                   JOIN gig g2 ON g2.gigid = q.gigid AND g2.gigstatus = 'G'
                   WHERE p.gigid = p_gigid
                     AND p.ontime < q.ontime + (q.duration + 60) * INTERVAL '1 minute'
                     AND q.ontime < p.ontime + (p.duration + 60) * INTERVAL '1 minute') THEN
            RAISE EXCEPTION 'BR-3: act travel gap too short for gig %', p_gigid;
        END IF;
    END IF;
END;
$$ LANGUAGE plpgsql;

-- Re-checks the rules for the gig affected by a change to act_gig
CREATE OR REPLACE FUNCTION trg_check_act_gig() RETURNS TRIGGER AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        PERFORM check_gig_rules(OLD.gigid);
    ELSE
        PERFORM check_gig_rules(NEW.gigid);
        IF TG_OP = 'UPDATE' AND OLD.gigid <> NEW.gigid THEN
            PERFORM check_gig_rules(OLD.gigid);
        END IF;
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

-- Re-checks the rules when a gig row is inserted or updated
CREATE OR REPLACE FUNCTION trg_check_gig() RETURNS TRIGGER AS $$
BEGIN
    PERFORM check_gig_rules(NEW.gigid);
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

-- BR-8: a gig must not sell more tickets than the venue's capacity.
-- Also rejects an email already used with a different name (Task 3 consistency).
CREATE OR REPLACE FUNCTION trg_check_ticket() RETURNS TRIGGER AS $$
DECLARE
    cap  INTEGER;
    sold INTEGER;
BEGIN
    -- Lock the gig row so concurrent purchases cannot both take the last seat
    PERFORM 1 FROM gig WHERE gigid = NEW.gigid FOR UPDATE;
    SELECT v.capacity INTO cap
      FROM gig g JOIN venue v ON v.venueid = g.venueid WHERE g.gigid = NEW.gigid;
    SELECT COUNT(*) INTO sold FROM ticket WHERE gigid = NEW.gigid;
    IF sold >= cap THEN
        RAISE EXCEPTION 'BR-8: gig % is sold out', NEW.gigid;
    END IF;
    IF EXISTS (SELECT 1 FROM ticket WHERE customeremail = NEW.customeremail
                                      AND customername <> NEW.customername) THEN
        RAISE EXCEPTION 'Email % already used with a different name', NEW.customeremail;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

-- Deferred: rules are checked at COMMIT once the whole line-up is in place
-- (the function still runs once per changed row).
CREATE CONSTRAINT TRIGGER act_gig_rules
    AFTER INSERT OR UPDATE OR DELETE ON act_gig
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION trg_check_act_gig();

CREATE CONSTRAINT TRIGGER gig_rules
    AFTER INSERT OR UPDATE ON gig
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION trg_check_gig();

CREATE TRIGGER ticket_rules BEFORE INSERT ON ticket
    FOR EACH ROW EXECUTE FUNCTION trg_check_ticket();

