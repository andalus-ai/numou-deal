CREATE TABLE proposals (
    tenant_id uuid NOT NULL,
    proposal_id uuid NOT NULL,
    deal_id uuid NOT NULL,
    status varchar(24) NOT NULL CHECK (status IN ('OPEN','ACCEPTED','REJECTED','WITHDRAWN','EXPIRED')),
    revision bigint NOT NULL CHECK (revision >= 1),
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    PRIMARY KEY (tenant_id, proposal_id),
    FOREIGN KEY (tenant_id, deal_id) REFERENCES deals(tenant_id, deal_id) ON DELETE RESTRICT,
    CHECK (updated_at >= created_at)
);

CREATE INDEX proposals_deal_idx ON proposals(tenant_id, deal_id, created_at);
CREATE INDEX proposals_tenant_status_idx ON proposals(tenant_id, status, updated_at);

CREATE TABLE proposal_revisions (
    tenant_id uuid NOT NULL,
    proposal_id uuid NOT NULL,
    version integer NOT NULL CHECK (version >= 1),
    supersedes_version integer NOT NULL CHECK (supersedes_version >= 0),
    proposed_by_party_id uuid NOT NULL,
    title varchar(500) NOT NULL,
    summary text NOT NULL,
    schema_id varchar(500) NOT NULL,
    schema_version integer NOT NULL CHECK (schema_version >= 1),
    proposed_at timestamptz NOT NULL,
    expires_at timestamptz,
    PRIMARY KEY (tenant_id, proposal_id, version),
    FOREIGN KEY (tenant_id, proposal_id) REFERENCES proposals(tenant_id, proposal_id) ON DELETE CASCADE,
    CHECK ((version = 1 AND supersedes_version = 0)
        OR (version > 1 AND supersedes_version = version - 1)),
    CHECK (expires_at IS NULL OR expires_at > proposed_at)
);

CREATE TABLE proposal_revision_recipients (
    tenant_id uuid NOT NULL,
    proposal_id uuid NOT NULL,
    revision_version integer NOT NULL,
    party_id uuid NOT NULL,
    PRIMARY KEY (tenant_id, proposal_id, revision_version, party_id),
    FOREIGN KEY (tenant_id, proposal_id, revision_version)
        REFERENCES proposal_revisions(tenant_id, proposal_id, version) ON DELETE CASCADE
);

CREATE TABLE proposal_revision_terms (
    tenant_id uuid NOT NULL,
    proposal_id uuid NOT NULL,
    revision_version integer NOT NULL,
    ordinal integer NOT NULL CHECK (ordinal >= 0),
    term_code varchar(128) NOT NULL,
    label varchar(500) NOT NULL,
    value_type varchar(24) NOT NULL CHECK (value_type IN ('TEXT','DECIMAL','BOOLEAN','DATE','REFERENCE')),
    canonical_value text NOT NULL,
    unit_code varchar(128),
    PRIMARY KEY (tenant_id, proposal_id, revision_version, ordinal),
    UNIQUE (tenant_id, proposal_id, revision_version, term_code),
    FOREIGN KEY (tenant_id, proposal_id, revision_version)
        REFERENCES proposal_revisions(tenant_id, proposal_id, version) ON DELETE CASCADE
);

CREATE TABLE proposal_responses (
    tenant_id uuid NOT NULL,
    proposal_id uuid NOT NULL,
    revision_version integer NOT NULL,
    party_id uuid NOT NULL,
    decision varchar(24) NOT NULL CHECK (decision IN ('ACCEPTED','REJECTED','COUNTERED')),
    responded_at timestamptz NOT NULL,
    reason text NOT NULL DEFAULT '',
    PRIMARY KEY (tenant_id, proposal_id, revision_version, party_id),
    FOREIGN KEY (tenant_id, proposal_id, revision_version, party_id)
        REFERENCES proposal_revision_recipients(tenant_id, proposal_id, revision_version, party_id)
        ON DELETE RESTRICT
);

CREATE TABLE proposal_accepted_terms (
    tenant_id uuid NOT NULL,
    proposal_id uuid NOT NULL,
    revision_version integer NOT NULL,
    accepted_at timestamptz NOT NULL,
    PRIMARY KEY (tenant_id, proposal_id),
    UNIQUE (tenant_id, proposal_id, revision_version),
    FOREIGN KEY (tenant_id, proposal_id, revision_version)
        REFERENCES proposal_revisions(tenant_id, proposal_id, version) ON DELETE RESTRICT
);

CREATE TABLE proposal_accepted_recipients (
    tenant_id uuid NOT NULL,
    proposal_id uuid NOT NULL,
    revision_version integer NOT NULL,
    party_id uuid NOT NULL,
    PRIMARY KEY (tenant_id, proposal_id, party_id),
    FOREIGN KEY (tenant_id, proposal_id, revision_version)
        REFERENCES proposal_accepted_terms(tenant_id, proposal_id, revision_version) ON DELETE RESTRICT,
    FOREIGN KEY (tenant_id, proposal_id, revision_version, party_id)
        REFERENCES proposal_revision_recipients(tenant_id, proposal_id, revision_version, party_id)
        ON DELETE RESTRICT
);

CREATE FUNCTION reject_proposal_history_mutation() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'proposal history is append-only: % is not permitted on %',
        TG_OP, TG_TABLE_NAME USING ERRCODE = '55000';
END;
$$;

CREATE TRIGGER proposal_revisions_append_only
    BEFORE UPDATE OR DELETE ON proposal_revisions
    FOR EACH ROW EXECUTE FUNCTION reject_proposal_history_mutation();
CREATE TRIGGER proposal_revision_recipients_append_only
    BEFORE UPDATE OR DELETE ON proposal_revision_recipients
    FOR EACH ROW EXECUTE FUNCTION reject_proposal_history_mutation();
CREATE TRIGGER proposal_revision_terms_append_only
    BEFORE UPDATE OR DELETE ON proposal_revision_terms
    FOR EACH ROW EXECUTE FUNCTION reject_proposal_history_mutation();
CREATE TRIGGER proposal_responses_append_only
    BEFORE UPDATE OR DELETE ON proposal_responses
    FOR EACH ROW EXECUTE FUNCTION reject_proposal_history_mutation();
CREATE TRIGGER proposal_accepted_terms_append_only
    BEFORE UPDATE OR DELETE ON proposal_accepted_terms
    FOR EACH ROW EXECUTE FUNCTION reject_proposal_history_mutation();
CREATE TRIGGER proposal_accepted_recipients_append_only
    BEFORE UPDATE OR DELETE ON proposal_accepted_recipients
    FOR EACH ROW EXECUTE FUNCTION reject_proposal_history_mutation();

ALTER TABLE proposals ENABLE ROW LEVEL SECURITY;
ALTER TABLE proposals FORCE ROW LEVEL SECURITY;
CREATE POLICY proposals_tenant_scope ON proposals
    USING (tenant_id = current_setting('app.tenant_id', true)::uuid)
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true)::uuid);

ALTER TABLE proposal_revisions ENABLE ROW LEVEL SECURITY;
ALTER TABLE proposal_revisions FORCE ROW LEVEL SECURITY;
CREATE POLICY proposal_revisions_tenant_scope ON proposal_revisions
    USING (tenant_id = current_setting('app.tenant_id', true)::uuid)
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true)::uuid);

ALTER TABLE proposal_revision_recipients ENABLE ROW LEVEL SECURITY;
ALTER TABLE proposal_revision_recipients FORCE ROW LEVEL SECURITY;
CREATE POLICY proposal_revision_recipients_tenant_scope ON proposal_revision_recipients
    USING (tenant_id = current_setting('app.tenant_id', true)::uuid)
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true)::uuid);

ALTER TABLE proposal_revision_terms ENABLE ROW LEVEL SECURITY;
ALTER TABLE proposal_revision_terms FORCE ROW LEVEL SECURITY;
CREATE POLICY proposal_revision_terms_tenant_scope ON proposal_revision_terms
    USING (tenant_id = current_setting('app.tenant_id', true)::uuid)
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true)::uuid);

ALTER TABLE proposal_responses ENABLE ROW LEVEL SECURITY;
ALTER TABLE proposal_responses FORCE ROW LEVEL SECURITY;
CREATE POLICY proposal_responses_tenant_scope ON proposal_responses
    USING (tenant_id = current_setting('app.tenant_id', true)::uuid)
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true)::uuid);

ALTER TABLE proposal_accepted_terms ENABLE ROW LEVEL SECURITY;
ALTER TABLE proposal_accepted_terms FORCE ROW LEVEL SECURITY;
CREATE POLICY proposal_accepted_terms_tenant_scope ON proposal_accepted_terms
    USING (tenant_id = current_setting('app.tenant_id', true)::uuid)
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true)::uuid);

ALTER TABLE proposal_accepted_recipients ENABLE ROW LEVEL SECURITY;
ALTER TABLE proposal_accepted_recipients FORCE ROW LEVEL SECURITY;
CREATE POLICY proposal_accepted_recipients_tenant_scope ON proposal_accepted_recipients
    USING (tenant_id = current_setting('app.tenant_id', true)::uuid)
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true)::uuid);
