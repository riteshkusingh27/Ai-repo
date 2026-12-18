package com.example.airepo.search;

import java.util.StringJoiner;

final class VectorLiteral {

    private VectorLiteral() {}

    static String encode(float[] values) {
        var literal = new StringJoiner(",", "[", "]");
        for (float value : values) {
            if (!Float.isFinite(value)) {
                throw new IllegalArgumentException("A vector component must be finite.");
            }
            literal.add(Float.toString(value));
        }
        return literal.toString();
    }
}
