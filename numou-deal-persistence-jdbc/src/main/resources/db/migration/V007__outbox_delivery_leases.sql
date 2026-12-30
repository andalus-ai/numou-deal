ALTER TABLE deal_outbox
    ADD COLUMN available_at timestamptz NOT NULL DEFAULT now(),
    ADD COLUMN locked_by uuid,
    ADD COLUMN lease_token uuid,
    ADD COLUMN lease_until timestamptz,
    ADD COLUMN last_error text,
    ADD COLUMN dead_lettered_at timestamptz;

ALTER TABLE deal_outbox
    ADD CONSTRAINT deal_outbox_lease_pair_check
        CHECK ((locked_by IS NULL) = (lease_until IS NULL)
           AND (locked_by IS NULL) = (lease_token IS NULL)),
    ADD CONSTRAINT deal_outbox_terminal_state_check
        CHECK (NOT (published_at IS NOT NULL AND dead_lettered_at IS NOT NULL)),
    ADD CONSTRAINT deal_outbox_lease_state_check
        CHECK (published_at IS NULL OR locked_by IS NULL);

CREATE INDEX deal_outbox_claim_idx
    ON deal_outbox (tenant_id, available_at, created_at, event_id)
    WHERE published_at IS NULL AND dead_lettered_at IS NULL;
