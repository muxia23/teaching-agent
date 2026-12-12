package com.teachingagent.ai.provider;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

@Component
@ConditionalOnProperty(prefix = "app.providers", name = "embedding", havingValue = "mock", matchIfMissing = true)
public class MockEmbeddingProvider implements EmbeddingProvider {

    private static final int DEFAULT_DIMS = 1024;
    private final Random random = new Random(42);

    @Override
    public List<Float> embed(String text) {
        return generateVector(text);
    }

    @Override
    public List<List<Float>> embed(List<String> texts) {
        List<List<Float>> results = new ArrayList<>();
        for (String text : texts) {
            results.add(generateVector(text));
        }
        return results;
    }

    @Override
    public String provider() {
        return "mock";
    }

    @Override
    public boolean configured() {
        return true;
    }

    private List<Float> generateVector(String seed) {
        Random r = new Random(seed == null ? 0 : seed.hashCode());
        List<Float> vector = new ArrayList<>(DEFAULT_DIMS);
        for (int i = 0; i < DEFAULT_DIMS; i++) {
            vector.add((float) r.nextGaussian());
        }
        return vector;
    }
}
