package com.opspilot.controller;

import com.opspilot.dto.request.RequestUploadAttachmentRequest;
import com.opspilot.dto.response.PresignedUploadResponse;
import com.opspilot.dto.response.TicketAttachmentResponse;
import com.opspilot.security.CurrentUser;
import com.opspilot.service.TicketAttachmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@ConditionalOnProperty(
        prefix = "opspilot.aws.s3",
        name = "enabled",
        havingValue = "true"
)
@RestController
@RequestMapping("/api/v1/tickets/{ticketId}/attachments")
@Tag(name = "Ticket Attachments")
@SecurityRequirement(name = "bearerAuth")
@RequiredArgsConstructor
public class TicketAttachmentController {

    private final TicketAttachmentService attachmentService;

    @PostMapping
    @Operation(
            summary = "Request attachment upload",
            description = "Registers a pending attachment and returns a presigned URL. "
                    + "The client must upload the file with a PUT request to the returned URL, "
                    + "using the same Content-Type informed here, and then confirm the upload."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Attachment registered and upload URL generated"),
            @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "403", ref = "#/components/responses/Forbidden"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    })
    public ResponseEntity<PresignedUploadResponse> requestUpload(
            @Parameter(description = "Ticket identifier") @PathVariable UUID ticketId,
            @Valid @RequestBody RequestUploadAttachmentRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        PresignedUploadResponse response = attachmentService.requestUpload(
                ticketId,
                CurrentUser.getTenantId(jwt),
                CurrentUser.getUserId(jwt),
                request
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/{attachmentId}/confirm")
    @Operation(
            summary = "Confirm attachment upload",
            description = "Checks that the file exists in storage with the declared size and "
                    + "content type, then marks the attachment as uploaded."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Upload confirmed"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "403", ref = "#/components/responses/Forbidden"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound"),
            @ApiResponse(responseCode = "409", ref = "#/components/responses/Conflict")
    })
    public ResponseEntity<Void> confirmUpload(
            @Parameter(description = "Ticket identifier") @PathVariable UUID ticketId,
            @Parameter(description = "Attachment identifier") @PathVariable UUID attachmentId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        attachmentService.confirmUpload(
                ticketId,
                attachmentId,
                CurrentUser.getTenantId(jwt),
                CurrentUser.getUserId(jwt)
        );

        return ResponseEntity.noContent().build();
    }

    @GetMapping
    @Operation(
            summary = "List ticket attachments",
            description = "Lists the ticket attachments in chronological order."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Ticket attachments returned"),
            @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthorized"),
            @ApiResponse(responseCode = "403", ref = "#/components/responses/Forbidden"),
            @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    })
    public ResponseEntity<List<TicketAttachmentResponse>> listAttachments(
            @Parameter(description = "Ticket identifier") @PathVariable UUID ticketId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(attachmentService.listAttachments(
                ticketId,
                CurrentUser.getTenantId(jwt)
        ));
    }
}
