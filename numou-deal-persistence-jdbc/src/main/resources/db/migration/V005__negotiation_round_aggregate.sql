CREATE TABLE negotiation_rounds (
    tenant_id uuid NOT NULL,
    round_id uuid NOT NULL,
    deal_id uuid NOT NULL,
    round_number integer NOT NULL CHECK (round_number >= 1),
    status varchar(16) NOT NULL CHECK (status IN ('OPEN','CLOSED','CANCELLED')),
    opened_at timestamptz NOT NULL,
    closed_at timestamptz,
    revision bigint NOT NULL CHECK (revision >= 1),
    PRIMARY KEY (tenant_id, round_id),
    UNIQUE (tenant_id, deal_id, round_number),
    UNIQUE (tenant_id, round_id, deal_id),
    FOREIGN KEY (tenant_id, deal_id) REFERENCES deals(tenant_id, deal_id) ON DELETE RESTRICT,
    CHECK ((status = 'CLOSED' AND closed_at IS NOT NULL)
        OR (status IN ('OPEN','CANCELLED') AND closed_at IS NULL)),
    CHECK (closed_at IS NULL OR closed_at >= opened_at)
);
CREATE INDEX negotiation_rounds_deal_idx ON negotiation_rounds(tenant_id, deal_id, round_number);

CREATE TABLE negotiation_round_proposals (
    tenant_id uuid NOT NULL,
    round_id uuid NOT NULL,
    proposal_id uuid NOT NULL,
    PRIMARY KEY (tenant_id, round_id, proposal_id),
    FOREIGN KEY (tenant_id, round_id)
        REFERENCES negotiation_rounds(tenant_id, round_id) ON DELETE CASCADE,
    FOREIGN KEY (tenant_id, proposal_id)
        REFERENCES proposals(tenant_id, proposal_id) ON DELETE RESTRICT
);

CREATE TABLE negotiation_round_issues (
    tenant_id uuid NOT NULL,
    round_id uuid NOT NULL,
    issue_id uuid NOT NULL,
    deal_id uuid NOT NULL,
    code varchar(128) NOT NULL,
    description text NOT NULL,
    raised_by_party_id uuid NOT NULL,
    status varchar(16) NOT NULL CHECK (status IN ('OPEN','RESOLVED','WITHDRAWN')),
    resolution text NOT NULL DEFAULT '',
    resolved_by_party_id uuid,
    raised_at timestamptz NOT NULL,
    resolved_at timestamptz,
    withdrawn_by_party_id uuid,
    withdrawn_at timestamptz,
    revision bigint NOT NULL CHECK (revision >= 1),
    PRIMARY KEY (tenant_id, round_id, issue_id),
    FOREIGN KEY (tenant_id, round_id, deal_id)
        REFERENCES negotiation_rounds(tenant_id, round_id, deal_id) ON DELETE CASCADE,
    FOREIGN KEY (tenant_id, deal_id) REFERENCES deals(tenant_id, deal_id) ON DELETE RESTRICT,
    CHECK ((status = 'RESOLVED' AND resolution <> ''
            AND resolved_by_party_id IS NOT NULL AND resolved_at IS NOT NULL
            AND withdrawn_by_party_id IS NULL AND withdrawn_at IS NULL)
        OR (status = 'WITHDRAWN' AND resolved_by_party_id IS NULL AND resolved_at IS NULL
            AND withdrawn_by_party_id IS NOT NULL AND withdrawn_at IS NOT NULL)
        OR (status = 'OPEN' AND resolved_by_party_id IS NULL AND resolved_at IS NULL
            AND withdrawn_by_party_id IS NULL AND withdrawn_at IS NULL)),
    CHECK (resolved_at IS NULL OR resolved_at >= raised_at),
    CHECK (withdrawn_at IS NULL OR withdrawn_at >= raised_at)
);
CREATE INDEX negotiation_round_issues_status_idx
    ON negotiation_round_issues(tenant_id, round_id, status);

CREATE TABLE negotiation_issue_history (
    tenant_id uuid NOT NULL,
    round_id uuid NOT NULL,
    issue_id uuid NOT NULL,
    issue_revision bigint NOT NULL CHECK (issue_revision >= 1),
    event_type varchar(16) NOT NULL CHECK (event_type IN ('RAISED','RESOLVED','WITHDRAWN')),
    actor_party_id uuid NOT NULL,
    occurred_at timestamptz NOT NULL,
    resolution text NOT NULL DEFAULT '',
    PRIMARY KEY (tenant_id, round_id, issue_id, issue_revision),
    FOREIGN KEY (tenant_id, round_id, issue_id)
        REFERENCES negotiation_round_issues(tenant_id, round_id, issue_id) ON DELETE RESTRICT,
    CHECK ((event_type = 'RESOLVED' AND resolution <> '')
        OR (event_type IN ('RAISED','WITHDRAWN') AND resolution = ''))
);

CREATE FUNCTION reject_negotiation_history_mutation() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'negotiation history is append-only: % is not permitted on %',
        TG_OP, TG_TABLE_NAME USING ERRCODE = '55000';
END;
$$;
CREATE TRIGGER negotiation_round_proposals_append_only
    BEFORE UPDATE OR DELETE ON negotiation_round_proposals
    FOR EACH ROW EXECUTE FUNCTION reject_negotiation_history_mutation();
CREATE TRIGGER negotiation_issue_history_append_only
    BEFORE UPDATE OR DELETE ON negotiation_issue_history
    FOR EACH ROW EXECUTE FUNCTION reject_negotiation_history_mutation();

CREATE FUNCTION protect_negotiation_issue_identity() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.tenant_id <> OLD.tenant_id OR NEW.round_id <> OLD.round_id
       OR NEW.issue_id <> OLD.issue_id OR NEW.deal_id <> OLD.deal_id
       OR NEW.code <> OLD.code OR NEW.description <> OLD.description
       OR NEW.raised_by_party_id <> OLD.raised_by_party_id OR NEW.raised_at <> OLD.raised_at
       OR NEW.revision <> OLD.revision + 1 OR OLD.status <> 'OPEN'
       OR NEW.status NOT IN ('RESOLVED','WITHDRAWN') THEN
        RAISE EXCEPTION 'negotiation issue identity/history is immutable';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER negotiation_issue_identity_immutable
    BEFORE UPDATE ON negotiation_round_issues
    FOR EACH ROW EXECUTE FUNCTION protect_negotiation_issue_identity();

ALTER TABLE negotiation_rounds ENABLE ROW LEVEL SECURITY;
ALTER TABLE negotiation_rounds FORCE ROW LEVEL SECURITY;
CREATE POLICY negotiation_rounds_tenant_scope ON negotiation_rounds
    USING (tenant_id = current_setting('app.tenant_id', true)::uuid)
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true)::uuid);

ALTER TABLE negotiation_round_proposals ENABLE ROW LEVEL SECURITY;
ALTER TABLE negotiation_round_proposals FORCE ROW LEVEL SECURITY;
CREATE POLICY negotiation_round_proposals_tenant_scope ON negotiation_round_proposals
    USING (tenant_id = current_setting('app.tenant_id', true)::uuid)
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true)::uuid);

ALTER TABLE negotiation_round_issues ENABLE ROW LEVEL SECURITY;
ALTER TABLE negotiation_round_issues FORCE ROW LEVEL SECURITY;
CREATE POLICY negotiation_round_issues_tenant_scope ON negotiation_round_issues
    USING (tenant_id = current_setting('app.tenant_id', true)::uuid)
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true)::uuid);

ALTER TABLE negotiation_issue_history ENABLE ROW LEVEL SECURITY;
ALTER TABLE negotiation_issue_history FORCE ROW LEVEL SECURITY;
CREATE POLICY negotiation_issue_history_tenant_scope ON negotiation_issue_history
    USING (tenant_id = current_setting('app.tenant_id', true)::uuid)
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true)::uuid);
