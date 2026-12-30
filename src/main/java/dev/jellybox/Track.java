package dev.jellybox;

import java.io.InputStream;

public record Track(String name, String format, Source source) {
    @FunctionalInterface
    public interface Source {
        InputStream open() throws Exception;
    }
}
