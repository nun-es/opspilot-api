package com.opspilot.storage;
import org.junit.jupiter.api.*;import java.io.*;import java.nio.charset.StandardCharsets;import java.nio.file.*;import static org.assertj.core.api.Assertions.*;
class LocalStorageProviderTest{
 private Path root;private LocalStorageProvider storage;
 @BeforeEach void setup()throws IOException{root=Files.createTempDirectory("opspilot-storage-test");storage=new LocalStorageProvider(root.toString());}
 @Test void storesReadsAndDeletesPrivateObject()throws IOException{byte[] content="support log".getBytes(StandardCharsets.UTF_8);storage.put("tenant/ticket/object",new ByteArrayInputStream(content),content.length,"text/plain");try(var object=storage.get("tenant/ticket/object").content()){assertThat(object.readAllBytes()).isEqualTo(content);}storage.delete("tenant/ticket/object");assertThatThrownBy(()->storage.get("tenant/ticket/object")).isInstanceOf(IOException.class);}
 @Test void blocksPathTraversal(){assertThatThrownBy(()->storage.put("../../escape",InputStream.nullInputStream(),1,"text/plain")).isInstanceOf(SecurityException.class);}
}
