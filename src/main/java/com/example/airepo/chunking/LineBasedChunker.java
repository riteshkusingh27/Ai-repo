package com.example.airepo.chunking;

import com.example.airepo.ingestion.SourceFile;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

@Component
public class LineBasedChunker implements CodeChunker {

    private static final Pattern LINE_BREAK = Pattern.compile("\\R");
    private final ChunkingProperties properties;

    LineBasedChunker(ChunkingProperties properties) {
        this.properties = properties;
    }

    @Override
    public List<CodeChunk> chunk(SourceFile file) {
        return chunk(file.content(), 1, null, null);
    }

    List<CodeChunk> chunk(String content, int firstLine, String className, String symbol) {
        List<Piece> pieces = pieces(content, firstLine);
        List<CodeChunk> result = new ArrayList<>();
        int start = 0;
        while (start < pieces.size()) {
            int end = start;
            int characters = 0;
            int blankBoundary = -1;
            while (end < pieces.size() && characters + pieces.get(end).text().length() <= properties.maxCharacters()) {
                Piece piece = pieces.get(end++);
                characters += piece.text().length();
                if (piece.text().isBlank() && characters >= properties.maxCharacters() / 2) {
                    blankBoundary = end;
                }
            }
            if (end < pieces.size() && blankBoundary > start) {
                end = blankBoundary;
            }
            StringBuilder text = new StringBuilder();
            for (int index = start; index < end; index++) {
                text.append(pieces.get(index).text());
            }
            if (!text.toString().isBlank()) {
                result.add(new CodeChunk(text.toString(), pieces.get(start).line(), pieces.get(end - 1).line(),
                        className, symbol));
            }
            if (end == pieces.size()) {
                break;
            }
            int next = end;
            int firstOverlapLine = pieces.get(end - 1).line() - properties.overlapLines() + 1;
            while (properties.overlapLines() > 0 && next > start + 1
                    && pieces.get(next - 1).line() >= firstOverlapLine) {
                next--;
            }
            start = next;
        }
        return List.copyOf(result);
    }

    static List<String> lines(String content) {
        var lines = new ArrayList<String>();
        var matches = LINE_BREAK.matcher(content);
        int from = 0;
        while (matches.find()) {
            lines.add(content.substring(from, matches.end()));
            from = matches.end();
        }
        if (from < content.length()) {
            lines.add(content.substring(from));
        }
        return lines;
    }

    private List<Piece> pieces(String content, int firstLine) {
        var pieces = new ArrayList<Piece>();
        int number = firstLine;
        for (String line : lines(content)) {
            int from = 0;
            while (from < line.length()) {
                int to = Math.min(line.length(), from + properties.maxCharacters());
                if (to < line.length() && Character.isHighSurrogate(line.charAt(to - 1))) {
                    to--;
                }
                pieces.add(new Piece(number, line.substring(from, to)));
                from = to;
            }
            number++;
        }
        return pieces;
    }

    private record Piece(int line, String text) {}
}
