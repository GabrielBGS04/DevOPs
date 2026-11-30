package com.example.skillpath.ia.model;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
class VectorConfig {
    @Bean
    @Profile("!pgvector")
    VectorStore localVectors(EmbeddingModel embedding) {
        return SimpleVectorStore.builder(embedding).build();
    }

    @Bean
    @Profile("pgvector")
    VectorStore postgresVectors(JdbcTemplate jdbc, EmbeddingModel embedding,
            @Value("${af.rag.pgvector-dimensions:1024}") int dimensions,
            @Value("${af.rag.pgvector-schema:public}") String schema,
            @Value("${af.rag.pgvector-initialize-schema:false}") boolean initialize) {
        return PgVectorStore.builder(jdbc, embedding).dimensions(dimensions).schemaName(schema)
                .vectorTableName("af_corpus_vectors").initializeSchema(initialize)
                .indexType(PgVectorStore.PgIndexType.HNSW)
                .distanceType(PgVectorStore.PgDistanceType.COSINE_DISTANCE).build();
    }
}
