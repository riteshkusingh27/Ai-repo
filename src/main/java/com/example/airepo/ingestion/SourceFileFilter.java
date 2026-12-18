package com.example.airepo.ingestion;

import com.example.airepo.github.GitHubClient.TreeFile;
import org.springframework.stereotype.Component;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

@Component
class SourceFileFilter {

    private static final Set<String> EXCLUDED_FOLDERS = Set.of(
            ".git", ".idea", ".aws", ".ssh", "node_modules", "vendor", "target", "build", "dist", "coverage");
    private static final Pattern CREDENTIAL = Pattern.compile(
            "(?im)-----BEGIN [A-Z ]*PRIVATE KEY-----|(?:github_pat_|gh[pousr]_)[A-Za-z0-9_]{20,}"
                    + "|(?:AKIA|ASIA)[A-Z0-9]{16}"
                    + "|[\"']?(?:api[_-]?key|client[_-]?secret|password|access[_-]?token)[\"']?\\s*[:=]\\s*[\"'][^\"'\\r\\n]{12,}[\"']");

    private final IngestionProperties properties;
    private final LanguageDetector languages;

    SourceFileFilter(IngestionProperties properties, LanguageDetector languages) {
        this.properties = properties;
        this.languages = languages;
    }

    Optional<String> language(TreeFile file) {
        if (file.bytes() <= 0 || file.bytes() > properties.maxFileBytes() || file.path().length() > 2000) {
            return Optional.empty();
        }
        String path = file.path().toLowerCase(Locale.ROOT);
        String filename = path.substring(path.lastIndexOf('/') + 1);
        if (Arrays.stream(path.split("/", -1)).anyMatch(part -> part.isEmpty() || part.equals(".")
                || part.equals("..") || EXCLUDED_FOLDERS.contains(part))
                || filename.startsWith(".env") || filename.contains(".min.") || filename.contains(".generated.")
                || filename.startsWith("credentials.") || filename.startsWith("secrets.")) {
            return Optional.empty();
        }
        return languages.detect(path);
    }

    Optional<String> permittedContent(byte[] bytes) {
        try {
            String content = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            if (content.isBlank() || content.indexOf(0) >= 0 || CREDENTIAL.matcher(content).find()) {
                return Optional.empty();
            }
            return Optional.of(content);
        } catch (CharacterCodingException exception) {
            return Optional.empty();
        }
    }
}
