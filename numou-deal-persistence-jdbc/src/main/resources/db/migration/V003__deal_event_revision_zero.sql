ALTER TABLE deal_outbox DROP CONSTRAINT deal_outbox_resource_revision_check;
ALTER TABLE deal_outbox ADD CONSTRAINT deal_outbox_resource_revision_check CHECK (resource_revision >= 0);
