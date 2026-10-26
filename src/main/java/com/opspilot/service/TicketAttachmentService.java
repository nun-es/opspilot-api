package com.opspilot.service;
import com.opspilot.dto.response.TicketAttachmentResponse;
import com.opspilot.exception.*;
import com.opspilot.model.*;
import com.opspilot.repository.*;
import com.opspilot.storage.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import java.io.*;
import java.nio.file.*;
import java.util.*;

@Service @RequiredArgsConstructor
public class TicketAttachmentService{
 private final TicketAttachmentRepository repository;private final TicketRepository ticketRepository;private final UserRepository userRepository;private final StorageProvider storage;private final AttachmentMalwareScanner scanner;
 @Value("${app.attachments.max-file-size:10485760}") private long maxFileSize;
 @Value("${app.attachments.tenant-quota:1073741824}") private long tenantQuota;
 @Value("${app.attachments.allowed-types:image/png,image/jpeg,image/gif,application/pdf,text/plain,text/csv,application/zip,application/vnd.openxmlformats-officedocument.wordprocessingml.document}") private List<String> allowedTypes;
 @Transactional public TicketAttachmentResponse upload(UUID ticketId,UUID tenantId,UUID userId,MultipartFile file){Ticket ticket=ticketRepository.findByIdAndTenantId(ticketId,tenantId).orElseThrow(TicketNotFoundException::new);User user=userRepository.findByIdAndTenantId(userId,tenantId).orElseThrow(UserNotFoundException::new);if(file.isEmpty()||file.getSize()>maxFileSize)throw new IllegalArgumentException("File is empty or exceeds the configured size limit");if(repository.usedBytes(tenantId)+file.getSize()>tenantQuota)throw new IllegalStateException("Organization storage quota exceeded");Path temp=null;String key=tenantId+"/"+ticketId+"/"+UUID.randomUUID();try{temp=Files.createTempFile("opspilot-upload-",".bin");file.transferTo(temp);String detected=detect(temp,file.getOriginalFilename());if(!allowedTypes.contains(detected))throw new IllegalArgumentException("File type is not allowed");scanner.scan(temp);String name=sanitize(file.getOriginalFilename());try(InputStream in=Files.newInputStream(temp)){storage.put(key,in,file.getSize(),detected);}TicketAttachment value=repository.save(new TicketAttachment(ticket,user,name,key,detected,file.getSize()));return response(value);}catch(IOException e){try{storage.delete(key);}catch(Exception ignored){}throw new UncheckedIOException("Attachment storage failed",e);}finally{if(temp!=null)try{Files.deleteIfExists(temp);}catch(IOException ignored){}}}
 @Transactional(readOnly=true) public List<TicketAttachmentResponse> list(UUID ticketId,UUID tenantId){ticketRepository.findByIdAndTenantId(ticketId,tenantId).orElseThrow(TicketNotFoundException::new);return repository.findAllByTenantIdAndTicketIdOrderByCreatedAtAsc(tenantId,ticketId).stream().filter(a->!a.isDeletionPending()).map(this::response).toList();}
 @Transactional(readOnly=true) public Download download(UUID ticketId,UUID attachmentId,UUID tenantId){ticketRepository.findByIdAndTenantId(ticketId,tenantId).orElseThrow(TicketNotFoundException::new);TicketAttachment a=repository.findByIdAndTenantId(attachmentId,tenantId).filter(v->v.getTicketId().equals(ticketId)&&!v.isDeletionPending()).orElseThrow(()->new NoSuchElementException("Attachment not found"));try{return new Download(a.getOriginalName(),a.getContentType(),a.getSizeBytes(),storage.get(a.getObjectKey()).content());}catch(IOException e){throw new UncheckedIOException(e);}}
 @Transactional public void delete(UUID ticketId,UUID attachmentId,UUID tenantId){TicketAttachment a=repository.findByIdAndTenantId(attachmentId,tenantId).filter(v->v.getTicketId().equals(ticketId)).orElseThrow(()->new NoSuchElementException("Attachment not found"));try{storage.delete(a.getObjectKey());repository.delete(a);}catch(IOException e){a.markDeletionPending();}}
 private TicketAttachmentResponse response(TicketAttachment a){return new TicketAttachmentResponse(a.getId(),a.getTicketId(),a.getOriginalName(),a.getContentType(),a.getSizeBytes(),a.getUploadedBy(),a.getCreatedAt());}
 private String sanitize(String value){String name=Optional.ofNullable(value).orElse("attachment").replaceAll("[\\r\\n\\\\/]","_").replaceAll("[^\\p{L}\\p{N}._ -]","_").trim();return name.isBlank()?"attachment":name.substring(0,Math.min(255,name.length()));}
 private String detect(Path path,String name)throws IOException{byte[] b=Files.readAllBytes(path);if(b.length>=8&&b[0]==(byte)0x89&&b[1]=='P'&&b[2]=='N'&&b[3]=='G')return "image/png";if(b.length>=3&&b[0]==(byte)0xff&&b[1]==(byte)0xd8&&b[2]==(byte)0xff)return "image/jpeg";if(b.length>=6&&new String(b,0,6).startsWith("GIF8"))return "image/gif";if(b.length>=5&&new String(b,0,5).equals("%PDF-"))return "application/pdf";if(b.length>=4&&b[0]=='P'&&b[1]=='K'){return name!=null&&name.toLowerCase(Locale.ROOT).endsWith(".docx")?"application/vnd.openxmlformats-officedocument.wordprocessingml.document":"application/zip";}for(byte value:b)if(value==0)return "application/octet-stream";return name!=null&&name.toLowerCase(Locale.ROOT).endsWith(".csv")?"text/csv":"text/plain";}
 public record Download(String name,String contentType,long size,InputStream content){}
}
