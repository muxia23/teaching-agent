package com.teachingagent.infra.adapter;

import java.util.List;

public interface OcrAdapter {

    OcrResult recognize(byte[] bytes, String fileName);

    record OcrResult(String text, List<OcrBlock> blocks) {
    }

    record OcrBlock(int blockIndex,
                    String text,
                    BoundingBox bbox,
                    List<Point> coordinates,
                    Double confidence) {
    }

    record BoundingBox(int x, int y, int width, int height) {
    }

    record Point(int x, int y) {
    }
}
