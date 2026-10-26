package com.opspilot.storage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import java.io.*;
import java.nio.file.*;

@Component @ConditionalOnProperty(name="app.attachments.storage",havingValue="local",matchIfMissing=true)
public class LocalStorageProvider implements StorageProvider {
    private final Path root;
    public LocalStorageProvider(@Value("${app.attachments.local-directory:./data/attachments}")String directory)throws IOException{root=Path.of(directory).toAbsolutePath().normalize();Files.createDirectories(root);}
    public void put(String key,InputStream content,long size,String type)throws IOException{Path target=safe(key);Files.createDirectories(target.getParent());Files.copy(content,target,StandardCopyOption.REPLACE_EXISTING);}
    public StoredObject get(String key)throws IOException{Path target=safe(key);return new StoredObject(Files.newInputStream(target),Files.size(target),Files.probeContentType(target));}
    public void delete(String key)throws IOException{Files.deleteIfExists(safe(key));}
    private Path safe(String key){Path resolved=root.resolve(key).normalize();if(!resolved.startsWith(root))throw new SecurityException("Invalid storage key");return resolved;}
}
