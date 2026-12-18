package com.example.airepo.ingestion;

import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Component
class LanguageDetector {

    private static final Map<String, String> LANGUAGES = Map.ofEntries(
            Map.entry("java", "Java"), Map.entry("py", "Python"), Map.entry("js", "JavaScript"),
            Map.entry("ts", "TypeScript"), Map.entry("jsx", "JavaScript"), Map.entry("tsx", "TypeScript"),
            Map.entry("go", "Go"), Map.entry("rs", "Rust"), Map.entry("sql", "SQL"),
            Map.entry("html", "HTML"), Map.entry("css", "CSS"), Map.entry("md", "Markdown"),
            Map.entry("xml", "XML"), Map.entry("yaml", "YAML"), Map.entry("yml", "YAML"),
            Map.entry("json", "JSON"), Map.entry("properties", "Properties"));

    Optional<String> detect(String path) {
        int dot = path.lastIndexOf('.');
        if (dot <= path.lastIndexOf('/')) {
            return Optional.empty();
        }
        return Optional.ofNullable(LANGUAGES.get(path.substring(dot + 1).toLowerCase(Locale.ROOT)));
    }
}
