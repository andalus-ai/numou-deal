CREATE TABLE negotiation_rounds (
    tenant_id uuid NOT NULL,
    round_id uuid NOT NULL,
    deal_id uuid NOT NULL,
    round_number integer NOT NULL CHECK (round_number > 0),
    status varchar(16) NOT NULL CHECK (status IN ('OPEN','CLOSED','CANCELLED')),
    opened_at timestamptz NOT NULL,
    closed_at timestamptz,
    revision bigint NOT NULL CHECK (revision >= 1),
    PRIMARY KEY (tenant_id, round_id),
    UNIQUE (tenant_id, deal_id, round_number),
    FOREIGN KEY (tenant_id, deal_id) REFERENCES deals(tenant_id, deal_id) ON DELETE RESTRICT,
    CHECK ((status = 'CLOSED') = (closed_at IS NOT NULL)),
    CHECK (closed_at IS NULL OR closed_at >= opened_at)
);
CREATE INDEX negotiation_rounds_deal_idx
    ON negotiation_rounds(tenant_id, deal_id, round_number);

CREATE TABLE negotiation_round_proposals (
    tenant_id uuid NOT NULL,
    round_id uuid NOT NULL,
    proposal_id uuid NOT NULL,
    PRIMARY KEY (tenant_id, round_id, proposal_id),
    FOREIGN KEY (tenant_id, round_id)
        REFERENCES negotiation_rounds(tenant_id, round_id) ON DELETE RESTRICT,
    FOREIGN KEY (tenant_id, proposal_id)
        REFERENCES proposals(tenant_id, proposal_id) ON DELETE RESTRICT
);

CREATE TABLE negotiation_issues (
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
    issue_revision bigint NOT NULL CHECK (issue_revision >= 1),
    withdrawn_by_party_id uuid,
    withdrawn_at timestamptz,
    PRIMARY KEY (tenant_id, round_id, issue_id),
    FOREIGN KEY (tenant_id, round_id)
        REFERENCES negotiation_rounds(tenant_id, round_id) ON DELETE RESTRICT,
    FOREIGN KEY (tenant_id, deal_id)
        REFERENCES deals(tenant_id, deal_id) ON DELETE RESTRICT,
    CHECK ((status = 'RESOLVED') = (resolved_at IS NOT NULL AND resolved_by_party_id IS NOT NULL)),
    CHECK ((status = 'WITHDRAWN') = (withdrawn_at IS NOT NULL AND withdrawn_by_party_id IS NOT NULL)),
    CHECK (resolved_at IS NULL OR resolved_at >= raised_at),
    CHECK (withdrawn_at IS NULL OR withdrawn_at >= raised_at)
);
CREATE INDEX negotiation_issues_round_idx
    ON negotiation_issues(tenant_id, round_id, raised_at);

CREATE TABLE negotiation_issue_history (
    tenant_id uuid NOT NULL,
    round_id uuid NOT NULL,
    issue_id uuid NOT NULL,
    issue_revision bigint NOT NULL CHECK (issue_revision >= 1),
    status varchar(16) NOT NULL CHECK (status IN ('OPEN','RESOLVED','WITHDRAWN')),
    resolution text NOT NULL DEFAULT '',
    resolved_by_party_id uuid,
    resolved_at timestamptz,
    withdrawn_by_party_id uuid,
    withdrawn_at timestamptz,
    PRIMARY KEY (tenant_id, round_id, issue_id, issue_revision),
    FOREIGN KEY (tenant_id, round_id, issue_id)
        REFERENCES negotiation_issues(tenant_id, round_id, issue_id) ON DELETE RESTRICT
);

CREATE FUNCTION reject_negotiation_issue_history_mutation() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'negotiation issue history is append-only: % is not permitted',
        TG_OP USING ERRCODE = '55000';
END;
$$;
CREATE TRIGGER negotiation_issue_history_append_only
    BEFORE UPDATE OR DELETE ON negotiation_issue_history
    FOR EACH ROW EXECUTE FUNCTION reject_negotiation_issue_history_mutation();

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

ALTER TABLE negotiation_issues ENABLE ROW LEVEL SECURITY;
ALTER TABLE negotiation_issues FORCE ROW LEVEL SECURITY;
CREATE POLICY negotiation_issues_tenant_scope ON negotiation_issues
    USING (tenant_id = current_setting('app.tenant_id', true)::uuid)
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true)::uuid);

ALTER TABLE negotiation_issue_history ENABLE ROW LEVEL SECURITY;
ALTER TABLE negotiation_issue_history FORCE ROW LEVEL SECURITY;
CREATE POLICY negotiation_issue_history_tenant_scope ON negotiation_issue_history
    USING (tenant_id = current_setting('app.tenant_id', true)::uuid)
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true)::uuid);
