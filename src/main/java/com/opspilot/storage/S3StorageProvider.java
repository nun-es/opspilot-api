package com.opspilot.storage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;

/** Minimal private S3-compatible client using AWS Signature V4; no object is made public. */
@Component @ConditionalOnProperty(name="app.attachments.storage",havingValue="s3")
public class S3StorageProvider implements StorageProvider {
    private static final DateTimeFormatter AMZ=DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);
    private final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final URI endpoint; private final String bucket,region,accessKey,secretKey;
    public S3StorageProvider(@Value("${app.attachments.s3.endpoint}")URI endpoint,@Value("${app.attachments.s3.bucket}")String bucket,
      @Value("${app.attachments.s3.region:us-east-1}")String region,@Value("${app.attachments.s3.access-key}")String accessKey,
      @Value("${app.attachments.s3.secret-key}")String secretKey){this.endpoint=endpoint;this.bucket=bucket;this.region=region;this.accessKey=accessKey;this.secretKey=secretKey;}
    public void put(String key,InputStream content,long size,String type)throws IOException{byte[] bytes=content.readAllBytes();send("PUT",key,bytes,type);}
    public StoredObject get(String key)throws IOException{HttpResponse<byte[]> r=send("GET",key,null,null);return new StoredObject(new ByteArrayInputStream(r.body()),r.body().length,r.headers().firstValue("content-type").orElse("application/octet-stream"));}
    public void delete(String key)throws IOException{send("DELETE",key,null,null);}
    private HttpResponse<byte[]> send(String method,String key,byte[] body,String type)throws IOException{
      try{Instant now=Instant.now();String date=AMZ.format(now);String shortDate=date.substring(0,8);String path="/"+encode(bucket)+"/"+encodePath(key);URI uri=endpoint.resolve(path);String host=uri.getAuthority();String hash=sha256(body==null?new byte[0]:body);
        String canonicalHeaders="host:"+host+"\n"+"x-amz-content-sha256:"+hash+"\n"+"x-amz-date:"+date+"\n";String signed="host;x-amz-content-sha256;x-amz-date";
        String canonical=method+"\n"+path+"\n\n"+canonicalHeaders+"\n"+signed+"\n"+hash;String scope=shortDate+"/"+region+"/s3/aws4_request";
        String stringToSign="AWS4-HMAC-SHA256\n"+date+"\n"+scope+"\n"+sha256(canonical.getBytes(StandardCharsets.UTF_8));
        byte[] signing=hmac(hmac(hmac(hmac(("AWS4"+secretKey).getBytes(StandardCharsets.UTF_8),shortDate),region),"s3"),"aws4_request");String signature=HexFormat.of().formatHex(hmac(signing,stringToSign));
        HttpRequest.Builder b=HttpRequest.newBuilder(uri).header("x-amz-date",date).header("x-amz-content-sha256",hash).header("Authorization","AWS4-HMAC-SHA256 Credential="+accessKey+"/"+scope+", SignedHeaders="+signed+", Signature="+signature);
        if(type!=null)b.header("Content-Type",type);b.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofByteArray(body));HttpResponse<byte[]> r=client.send(b.build(),HttpResponse.BodyHandlers.ofByteArray());if(r.statusCode()<200||r.statusCode()>=300)throw new IOException("S3 returned status "+r.statusCode());return r;
      }catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException("S3 request interrupted",e);}}
    private static String encode(String s){return URLEncoder.encode(s,StandardCharsets.UTF_8).replace("+","%20");}
    private static String encodePath(String s){return java.util.Arrays.stream(s.split("/",-1)).map(S3StorageProvider::encode).collect(java.util.stream.Collectors.joining("/"));}
    private static String sha256(byte[] value){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value));}catch(Exception e){throw new IllegalStateException(e);}}
    private static byte[] hmac(byte[] key,String value){try{Mac m=Mac.getInstance("HmacSHA256");m.init(new SecretKeySpec(key,"HmacSHA256"));return m.doFinal(value.getBytes(StandardCharsets.UTF_8));}catch(Exception e){throw new IllegalStateException(e);}}
}
