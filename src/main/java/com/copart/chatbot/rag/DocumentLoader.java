package com.copart.chatbot.rag;

import com.copart.chatbot.config.AiProperties;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/** Step 1 of the RAG pipeline: load every .txt file from the configured knowledge-base location. */
@Component
public class DocumentLoader {

    private final AiProperties ai;

    public DocumentLoader(AiProperties ai) {
        this.ai = ai;
    }

    public List<SourceDocument> load() {
        try {
            Resource[] resources = new PathMatchingResourcePatternResolver()
                    .getResources(ai.knowledgeBaseLocation());
            List<SourceDocument> docs = new ArrayList<>();
            for (Resource r : Arrays.stream(resources)
                    .sorted(Comparator.comparing(Resource::getFilename))
                    .toList()) {
                String content = new String(r.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                docs.add(new SourceDocument(r.getFilename(), content));
            }
            return docs;
        } catch (IOException e) {
            throw new UncheckedIOException("Could not load knowledge base from " + ai.knowledgeBaseLocation(), e);
        }
    }
}
