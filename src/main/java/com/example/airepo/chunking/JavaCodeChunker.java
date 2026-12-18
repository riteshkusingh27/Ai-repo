package com.example.airepo.chunking;

import com.example.airepo.ingestion.SourceFile;
import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.body.CallableDeclaration;
import com.github.javaparser.ast.body.TypeDeclaration;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Component
@Primary
public class JavaCodeChunker implements CodeChunker {

    private final LineBasedChunker lineChunker;

    JavaCodeChunker(LineBasedChunker lineChunker) {
        this.lineChunker = lineChunker;
    }

    @Override
    public List<CodeChunk> chunk(SourceFile file) {
        if (!"Java".equals(file.language())) {
            return lineChunker.chunk(file);
        }
        var parser = new JavaParser(new ParserConfiguration()
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21));
        var parsed = parser.parse(file.content());
        if (!parsed.isSuccessful() || parsed.getResult().isEmpty()) {
            return lineChunker.chunk(file);
        }
        List<String> lines = LineBasedChunker.lines(file.content());
        var symbols = new ArrayList<Symbol>();
        var unit = parsed.getResult().orElseThrow();
        unit.walk(node -> {
            if (node instanceof CallableDeclaration<?> declaration) {
                String type = declaration.findAncestor(TypeDeclaration.class)
                        .map(TypeDeclaration::getNameAsString).orElse(null);
                declaration.getRange().ifPresent(range -> symbols.add(
                        new Symbol(range.begin.line, range.end.line, type, declaration.getNameAsString())));
            }
        });
        if (symbols.isEmpty()) {
            String type = unit.getTypes().size() == 1 ? unit.getType(0).getNameAsString() : null;
            return lineChunker.chunk(file.content(), 1, type, null);
        }

        symbols.sort(Comparator.comparingInt(Symbol::start).thenComparing(
                Comparator.comparingInt(Symbol::end).reversed()));
        var chunks = new ArrayList<CodeChunk>();
        int next = 1;
        for (Symbol symbol : symbols) {
            if (symbol.start() < next) {
                continue;
            }
            chunks.addAll(segment(lines, next, symbol.start() - 1, null, null));
            chunks.addAll(segment(lines, symbol.start(), symbol.end(), symbol.type(), symbol.name()));
            next = symbol.end() + 1;
        }
        chunks.addAll(segment(lines, next, lines.size(), null, null));
        return List.copyOf(chunks);
    }

    private List<CodeChunk> segment(List<String> lines, int start, int end, String type, String name) {
        return lineChunker.chunk(String.join("", lines.subList(start - 1, end)), start, type, name);
    }

    private record Symbol(int start, int end, String type, String name) {}
}
