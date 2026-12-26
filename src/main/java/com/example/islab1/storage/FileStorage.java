package com.example.islab1.storage;

public interface FileStorage {

    String name();

    boolean isAvailable();

    void put(String key, byte[] data, String contentType);

    byte[] get(String key);

    boolean exists(String key);

    void delete(String key);
}
