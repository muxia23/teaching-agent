package com.teachingagent.ai.provider;

import java.util.List;

public interface EmbeddingProvider {

    List<Float> embed(String text);

    List<List<Float>> embed(List<String> texts);

    String provider();

    boolean configured();
}
