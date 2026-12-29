package tech.kayys.numou.deal.domain;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Metadata-only reference to a document owned by the canonical Document capability. */
public record EvidenceReference(UUID id, UUID tenantId, DealId dealId, String documentReference,
        EvidenceClassification classification, UUID submittedByPartyId, Instant submittedAt,
        String contentDigest) {
    public EvidenceReference {
        Objects.requireNonNull(id); Objects.requireNonNull(tenantId); Objects.requireNonNull(dealId);
        documentReference = required(documentReference, "documentReference");
        Objects.requireNonNull(classification); Objects.requireNonNull(submittedByPartyId);
        Objects.requireNonNull(submittedAt);
        contentDigest = contentDigest == null || contentDigest.isBlank() ? null : contentDigest.strip();
    }
    private static String required(String v, String n) {
        if (v == null || v.isBlank()) throw new IllegalArgumentException(n + " is required");
        return v.strip();
    }
}
