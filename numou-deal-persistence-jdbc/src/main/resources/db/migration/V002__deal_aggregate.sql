CREATE TABLE deals (
 tenant_id uuid NOT NULL, deal_id uuid NOT NULL, initiator_party_id uuid NOT NULL,
 deal_type varchar(64) NOT NULL, title varchar(500) NOT NULL, description text NOT NULL DEFAULT '',
 created_at timestamptz NOT NULL, status varchar(40) NOT NULL, revision bigint NOT NULL CHECK(revision>=0),
 PRIMARY KEY(tenant_id,deal_id)
);
CREATE TABLE deal_participants (
 tenant_id uuid NOT NULL, deal_id uuid NOT NULL, party_id uuid NOT NULL, roles text[] NOT NULL,
 participant_status varchar(24) NOT NULL, invited_at timestamptz NOT NULL, responded_at timestamptz,
 PRIMARY KEY(tenant_id,deal_id,party_id),
 FOREIGN KEY(tenant_id,deal_id) REFERENCES deals(tenant_id,deal_id) ON DELETE CASCADE
);
CREATE TABLE deal_transitions (
 tenant_id uuid NOT NULL, deal_id uuid NOT NULL, transition_revision bigint NOT NULL CHECK(transition_revision>0),
 from_status varchar(40), to_status varchar(40) NOT NULL, actor_id uuid NOT NULL,
 occurred_at timestamptz NOT NULL, reason text NOT NULL DEFAULT '',
 PRIMARY KEY(tenant_id,deal_id,transition_revision),
 FOREIGN KEY(tenant_id,deal_id) REFERENCES deals(tenant_id,deal_id) ON DELETE CASCADE
);
CREATE INDEX deals_tenant_status_idx ON deals(tenant_id,status,created_at);
CREATE INDEX deal_participants_party_idx ON deal_participants(tenant_id,party_id,deal_id);
ALTER TABLE deals ENABLE ROW LEVEL SECURITY;
ALTER TABLE deals FORCE ROW LEVEL SECURITY;
CREATE POLICY deals_tenant_scope ON deals USING(tenant_id=current_setting('app.tenant_id',true)::uuid)
 WITH CHECK(tenant_id=current_setting('app.tenant_id',true)::uuid);
ALTER TABLE deal_participants ENABLE ROW LEVEL SECURITY;
ALTER TABLE deal_participants FORCE ROW LEVEL SECURITY;
CREATE POLICY deal_participants_tenant_scope ON deal_participants USING(tenant_id=current_setting('app.tenant_id',true)::uuid)
 WITH CHECK(tenant_id=current_setting('app.tenant_id',true)::uuid);
ALTER TABLE deal_transitions ENABLE ROW LEVEL SECURITY;
ALTER TABLE deal_transitions FORCE ROW LEVEL SECURITY;
CREATE POLICY deal_transitions_tenant_scope ON deal_transitions USING(tenant_id=current_setting('app.tenant_id',true)::uuid)
 WITH CHECK(tenant_id=current_setting('app.tenant_id',true)::uuid);
