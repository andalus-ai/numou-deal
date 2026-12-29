package tech.kayys.numou.deal.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;
import java.util.regex.Pattern;

/** A schema-governed, immutable term value. Money and other canonical values use owner references. */
public record ProposalTerm(String code, String label, ProposalValueType valueType,
                           String canonicalValue, String unitCode) {
    private static final Pattern CODE = Pattern.compile("[a-z][a-z0-9_.-]{0,127}");

    public ProposalTerm {
        code = required(code, "code");
        if (!CODE.matcher(code).matches()) throw new IllegalArgumentException("term code must be a lowercase namespaced code");
        label = required(label, "label");
        Objects.requireNonNull(valueType, "valueType");
        canonicalValue = required(canonicalValue, "canonicalValue");
        unitCode = unitCode == null || unitCode.isBlank() ? null : unitCode.strip();
        canonicalValue = switch (valueType) {
            case TEXT, REFERENCE -> canonicalValue;
            case DECIMAL -> new BigDecimal(canonicalValue).stripTrailingZeros().toPlainString();
            case BOOLEAN -> {
                if (!canonicalValue.equals("true") && !canonicalValue.equals("false"))
                    throw new IllegalArgumentException("boolean term must be true or false");
                yield canonicalValue;
            }
            case DATE -> LocalDate.parse(canonicalValue).toString();
        };
    }

    private static String required(String value, String name) {
        Objects.requireNonNull(value, name);
        String normalized = value.strip();
        if (normalized.isEmpty()) throw new IllegalArgumentException(name + " cannot be blank");
        return normalized;
    }
}