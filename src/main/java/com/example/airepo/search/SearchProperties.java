package com.example.airepo.search;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("askrepo.search")
public record SearchProperties(@DefaultValue("8") int defaultLimit,
                               @DefaultValue("30") int candidates,
                               @DefaultValue("60") int rrfConstant) {
    public SearchProperties {
        if (defaultLimit < 1 || defaultLimit > 50 || candidates < defaultLimit || candidates > 100
                || rrfConstant < 1 || rrfConstant > 1000) {
            throw new IllegalArgumentException("Invalid code search limits.");
        }
    }
}
