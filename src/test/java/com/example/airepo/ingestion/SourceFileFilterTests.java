package com.example.airepo.ingestion;

import com.example.airepo.github.GitHubClient.TreeFile;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class SourceFileFilterTests {

    private final SourceFileFilter filter = new SourceFileFilter(new IngestionProperties(1000), new LanguageDetector());

    @Test
    void allowsCodeAndExcludesSensitiveOrGeneratedPaths() {
        assertThat(filter.language(new TreeFile("src/Order.java", "sha", 50))).contains("Java");
        for (String path : new String[]{"node_modules/index.js", "config/.env.properties", "a/app.min.js",
                "target/Generated.java", "config/secrets.json", "assets/logo.png"}) {
            assertThat(filter.language(new TreeFile(path, "sha", 50))).isEmpty();
        }
        assertThat(filter.language(new TreeFile("src/Huge.java", "sha", 1001))).isEmpty();
    }

    @Test
    void rejectsMalformedBinaryAndCredentialLikeContent() {
        assertThat(filter.permittedContent(new byte[]{(byte) 0xC0, (byte) 0xAF})).isEmpty();
        assertThat(filter.permittedContent(bytes("binary\u0000data"))).isEmpty();
        assertThat(filter.permittedContent(bytes("api_key = \"placeholder-credential-value\""))).isEmpty();
        assertThat(filter.permittedContent(bytes("  class Example {}\n"))).contains("  class Example {}\n");
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
