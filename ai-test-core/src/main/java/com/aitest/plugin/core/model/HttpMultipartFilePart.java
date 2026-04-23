package com.aitest.plugin.core.model;

import java.util.Arrays;

public final class HttpMultipartFilePart {

    private final String fieldName;
    private final String fileName;
    private final String contentType;
    private final byte[] bytes;

    public HttpMultipartFilePart(String fieldName,
                                 String fileName,
                                 String contentType,
                                 byte[] bytes) {
        this.fieldName = fieldName == null ? "" : fieldName.trim();
        this.fileName = fileName == null ? "" : fileName.trim();
        this.contentType = contentType == null ? "" : contentType.trim();
        this.bytes = bytes == null ? new byte[0] : Arrays.copyOf(bytes, bytes.length);
    }

    public String getFieldName() {
        return fieldName;
    }

    public String getFileName() {
        return fileName;
    }

    public String getContentType() {
        return contentType;
    }

    public byte[] getBytes() {
        return Arrays.copyOf(bytes, bytes.length);
    }
}
