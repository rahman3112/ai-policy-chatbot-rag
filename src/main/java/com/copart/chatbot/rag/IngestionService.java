package com.copart.chatbot.rag;

import com.copart.chatbot.llm.EmbeddingClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Runs once at startup: load documents -> chunk -> embed -> store.
 * If embedding fails (bad key, wrong model) the app fails fast with a clear error.
 */
@Service
public class IngestionService implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(IngestionService.class);

    private final DocumentLoader loader;
    private final Chunker chunker;
    private final EmbeddingClient embeddings;
    private final InMemoryVectorStore store;

    public IngestionService(DocumentLoader loader, Chunker chunker,
                            EmbeddingClient embeddings, InMemoryVectorStore store) {
        this.loader = loader;
        this.chunker = chunker;
        this.embeddings = embeddings;
        this.store = store;
    }

    @Override
    public void run(ApplicationArguments args) {
        ingest();
    }

    public void ingest() {
        List<SourceDocument> docs = loader.load();
        List<DocumentChunk> chunks = docs.stream().flatMap(d -> chunker.chunk(d).stream()).toList();
        List<float[]> vectors = embeddings.embed(chunks.stream().map(DocumentChunk::text).toList());

        store.clear();
        store.addAll(chunks, vectors);
        int totalTokens = chunks.stream().mapToInt(DocumentChunk::tokens).sum();
        log.info("Knowledge base ingested: {} documents, {} chunks, ~{} tokens, embedding dimension {}",
                docs.size(), chunks.size(), totalTokens, vectors.isEmpty() ? 0 : vectors.get(0).length);
    }
}
