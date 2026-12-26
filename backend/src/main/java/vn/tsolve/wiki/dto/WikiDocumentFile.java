package vn.tsolve.wiki.dto;

import org.springframework.core.io.InputStreamSource;

/** The original file. {@code content} opens it when it is sent; the reader must close the stream (AC-002.28). */
public record WikiDocumentFile(String fileName, String contentType, long fileSize, InputStreamSource content) {}
