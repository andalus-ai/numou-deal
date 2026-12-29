CREATE TABLE deal_outbox (
    event_id uuid PRIMARY KEY,
    tenant_id uuid NOT NULL,
    event_type varchar(200) NOT NULL,
    schema_version integer NOT NULL CHECK (schema_version > 0),
    actor_id uuid NOT NULL,
    actor_party_id uuid NOT NULL,
    correlation_id varchar(200) NOT NULL,
    causation_id varchar(200),
    deal_id uuid NOT NULL,
    resource_type varchar(80) NOT NULL,
    resource_id uuid NOT NULL,
    resource_revision bigint NOT NULL CHECK (resource_revision > 0),
    occurred_at timestamptz NOT NULL,
    payload jsonb NOT NULL,
    published_at timestamptz,
    attempts integer NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX deal_outbox_unpublished_idx ON deal_outbox (created_at, event_id) WHERE published_at IS NULL;
CREATE INDEX deal_outbox_tenant_deal_idx ON deal_outbox (tenant_id, deal_id, occurred_at);

CREATE TABLE deal_command_deduplication (
    tenant_id uuid NOT NULL,
    actor_id uuid NOT NULL,
    idempotency_key varchar(200) NOT NULL,
    request_fingerprint varchar(128) NOT NULL,
    resource_type varchar(80) NOT NULL,
    resource_id uuid NOT NULL,
    deal_id uuid NOT NULL,
    correlation_id varchar(200) NOT NULL,
    created_at timestamptz NOT NULL,
    PRIMARY KEY (tenant_id, actor_id, idempotency_key)
);
CREATE INDEX deal_command_deduplication_created_idx ON deal_command_deduplication (created_at);

ALTER TABLE deal_outbox ENABLE ROW LEVEL SECURITY;
ALTER TABLE deal_outbox FORCE ROW LEVEL SECURITY;
CREATE POLICY deal_outbox_tenant_scope ON deal_outbox
    USING (tenant_id = current_setting('app.tenant_id', true)::uuid)
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true)::uuid);

ALTER TABLE deal_command_deduplication ENABLE ROW LEVEL SECURITY;
ALTER TABLE deal_command_deduplication FORCE ROW LEVEL SECURITY;
CREATE POLICY deal_command_deduplication_tenant_scope ON deal_command_deduplication
    USING (tenant_id = current_setting('app.tenant_id', true)::uuid)
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true)::uuid);
