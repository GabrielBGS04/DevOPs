package com.example.skillpath.ia.model;

import com.example.skillpath.ia.Contrato.Fonte;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

@Component
final class InstitutionalCorpus {
    private static final int MAX_PASSAGE_LENGTH = 800;
    private static final String COURSE_RESOURCE = "corpus/catalogo.json";

    private record InstitutionalDocument(String id, String versao, String curso, String texto) { }
    record Passage(Fonte fonte, String curso, String texto) { }

    private final VectorStore vectors;
    private final int topK;
    private final double threshold;
    private final String indexVersion;
    private final Map<String, Passage> passages;
    private final String vectorSchema;
    private boolean indexed;

    InstitutionalCorpus(VectorStore vectors, ObjectMapper mapper,
            @Value("${af.rag.top-k:8}") int topK,
            @Value("${af.rag.similarity-threshold:0.56}") double threshold,
            @Value("${spring.ai.ollama.embedding.options.model:bge-m3}") String embeddingModel,
            @Value("${af.rag.pgvector-schema:public}") String vectorSchema) throws IOException {
        this.vectors = vectors;
        this.topK = topK;
        this.threshold = threshold;
        this.vectorSchema = vectorSchema;
        try (InputStream resource = new ClassPathResource(COURSE_RESOURCE).getInputStream()) {
            byte[] source = resource.readAllBytes();
            String versionMaterial = sha256(source) + ":" + embeddingModel + ":paragrafo-v1";
            indexVersion = sha256(versionMaterial.getBytes(StandardCharsets.UTF_8));
            passages = chunk(mapper.readValue(source, InstitutionalDocument[].class));
        }
    }

    List<Passage> search(String objective) {
        ensureIndexed();
        var matches = vectors.similaritySearch(SearchRequest.builder().query(objective).topK(topK)
                .similarityThreshold(threshold)
                .filterExpression("corpus == '" + indexVersion + "'").build());
        return matches.stream().map(doc -> passages.get(doc.getId())).filter(Objects::nonNull).distinct().toList();
    }

    Optional<Passage> find(String documentoId, String versao, String trechoId) {
        return passages.values().stream().filter(passage -> passage.fonte().documentoId().equals(documentoId)
                && passage.fonte().versao().equals(versao) && passage.fonte().trechoId().equals(trechoId)).findFirst();
    }

    synchronized void ensureIndexed() {
        if (indexed) {
            return;
        }
        if (vectors instanceof PgVectorStore postgres && persisted(postgres)) {
            indexed = true;
            return;
        }
        List<Document> docs = passages.entrySet().stream().map(entry -> new Document(entry.getKey(),
                entry.getValue().texto(), Map.of("corpus", indexVersion))).toList();
        vectors.add(docs);
        indexed = true;
    }

    private boolean persisted(PgVectorStore postgres) {
        JdbcTemplate jdbc = postgres.<JdbcTemplate>getNativeClient().orElseThrow();
        String schema = "\"" + vectorSchema.replace("\"", "\"\"") + "\"";
        List<String> savedIds = jdbc.queryForList("select id::text from " + schema
                + ".af_corpus_vectors where metadata->>'corpus' = ?", String.class, indexVersion);
        return new HashSet<>(savedIds).containsAll(passages.keySet());
    }

    private Map<String, Passage> chunk(InstitutionalDocument[] documents) {
        Map<String, Passage> result = new LinkedHashMap<>();
        for (InstitutionalDocument source : documents) {
            int sequence = 0;
            for (String paragraph : source.texto().strip().split("\\R\\s*\\R")) {
                if (paragraph.isBlank() || paragraph.length() > MAX_PASSAGE_LENGTH) {
                    throw new IllegalStateException("Parágrafo fora dos limites do corpus: " + source.id());
                }
                String reference = source.id() + "-" + ++sequence;
                var passage = new Passage(new Fonte(source.id(), source.versao(), reference, null),
                        source.curso(), paragraph.strip());
                String key = UUID.nameUUIDFromBytes((indexVersion + ":" + reference)
                        .getBytes(StandardCharsets.UTF_8)).toString();
                if (result.putIfAbsent(key, passage) != null) {
                    throw new IllegalStateException("Referência duplicada no corpus: " + reference);
                }
            }
        }
        return Collections.unmodifiableMap(result);
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
