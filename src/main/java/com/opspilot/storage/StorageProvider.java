package com.opspilot.storage;
import java.io.*;
public interface StorageProvider {
    void put(String key, InputStream content, long size, String contentType) throws IOException;
    StoredObject get(String key) throws IOException;
    void delete(String key) throws IOException;
    record StoredObject(InputStream content,long size,String contentType){}
}
