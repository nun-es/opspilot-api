package com.opspilot.controller;
import com.opspilot.dto.response.TicketAttachmentResponse;
import com.opspilot.security.CurrentUser;
import com.opspilot.service.TicketAttachmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.*;
@RestController @RequestMapping("/api/v1/tickets/{ticketId}/attachments") @RequiredArgsConstructor
public class TicketAttachmentController{
 private final TicketAttachmentService service;
 @PostMapping(consumes=MediaType.MULTIPART_FORM_DATA_VALUE) public ResponseEntity<TicketAttachmentResponse> upload(@PathVariable UUID ticketId,@RequestPart("file")MultipartFile file,@AuthenticationPrincipal Jwt jwt){return ResponseEntity.status(HttpStatus.CREATED).body(service.upload(ticketId,CurrentUser.getTenantId(jwt),CurrentUser.getUserId(jwt),file));}
 @GetMapping public List<TicketAttachmentResponse> list(@PathVariable UUID ticketId,@AuthenticationPrincipal Jwt jwt){return service.list(ticketId,CurrentUser.getTenantId(jwt));}
 @GetMapping("/{attachmentId}") public ResponseEntity<InputStreamResource> download(@PathVariable UUID ticketId,@PathVariable UUID attachmentId,@AuthenticationPrincipal Jwt jwt){var d=service.download(ticketId,attachmentId,CurrentUser.getTenantId(jwt));return ResponseEntity.ok().contentType(MediaType.parseMediaType(d.contentType())).contentLength(d.size()).header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(d.name()).build().toString()).header("X-Content-Type-Options","nosniff").body(new InputStreamResource(d.content()));}
 @DeleteMapping("/{attachmentId}") @PreAuthorize("hasAnyRole('ADMIN','MANAGER','AGENT')") public ResponseEntity<Void> delete(@PathVariable UUID ticketId,@PathVariable UUID attachmentId,@AuthenticationPrincipal Jwt jwt){service.delete(ticketId,attachmentId,CurrentUser.getTenantId(jwt));return ResponseEntity.noContent().build();}
}
