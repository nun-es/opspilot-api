package com.opspilot.config;

import com.opspilot.controller.AuthController;
import com.opspilot.controller.DashboardController;
import com.opspilot.controller.FeaturesController;
import com.opspilot.controller.OrganizationController;
import com.opspilot.controller.ManagedServiceController;
import com.opspilot.controller.SlaPolicyController;
import com.opspilot.controller.TeamController;
import com.opspilot.controller.TeamMemberController;
import com.opspilot.controller.TicketAttachmentController;
import com.opspilot.controller.TicketController;
import com.opspilot.controller.TicketSlaAlertController;
import com.opspilot.controller.UserController;
import com.opspilot.controller.IncidentController;
import com.opspilot.service.AuthService;
import com.opspilot.storage.s3.S3Properties;
import com.opspilot.service.DashboardService;
import com.opspilot.service.OrganizationService;
import com.opspilot.service.ManagedServiceService;
import com.opspilot.service.SlaPolicyService;
import com.opspilot.service.TeamMemberService;
import com.opspilot.service.TeamService;
import com.opspilot.service.TicketHistoryService;
import com.opspilot.service.TicketAttachmentService;
import com.opspilot.service.TicketCommentService;
import com.opspilot.service.TicketService;
import com.opspilot.service.TicketSlaAlertService;
import com.opspilot.service.UserInvitationService;
import com.opspilot.service.UserService;
import com.opspilot.service.ProfileService;
import com.opspilot.service.IncidentContainmentCopilotService;
import com.opspilot.service.IncidentService;
import com.opspilot.service.IncidentRealtimeService;
import org.junit.jupiter.api.Test;
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.configuration.SpringDocSecurityConfiguration;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.core.properties.SwaggerUiConfigProperties;
import org.springdoc.core.properties.SwaggerUiOAuthProperties;
import org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration;
import org.springdoc.webmvc.ui.SwaggerConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.hasItems;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {
        AuthController.class,
        OrganizationController.class,
        UserController.class,
        TeamController.class,
        TeamMemberController.class,
        ManagedServiceController.class,
        SlaPolicyController.class,
        TicketController.class,
        TicketAttachmentController.class,
        FeaturesController.class,
        TicketSlaAlertController.class,
        DashboardController.class,
        IncidentController.class
}, properties = "opspilot.aws.s3.enabled=true")
@Import({SecurityConfig.class, OpenApiConfig.class})
@ImportAutoConfiguration({
        SpringDocConfiguration.class,
        SpringDocSecurityConfiguration.class,
        SpringDocWebMvcConfiguration.class,
        SpringDocConfigProperties.class,
        SwaggerConfig.class,
        SwaggerUiConfigProperties.class,
        SwaggerUiOAuthProperties.class
})
class OpenApiDocumentationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;
    @MockitoBean
    private UserInvitationService userInvitationService;
    @MockitoBean
    private OrganizationService organizationService;
    @MockitoBean
    private UserService userService;
    @MockitoBean
    private ProfileService profileService;
    @MockitoBean
    private TeamService teamService;
    @MockitoBean
    private TeamMemberService teamMemberService;
    @MockitoBean
    private ManagedServiceService managedServiceService;
    @MockitoBean
    private SlaPolicyService slaPolicyService;
    @MockitoBean
    private TicketService ticketService;
    @MockitoBean
    private TicketHistoryService ticketHistoryService;
    @MockitoBean
    private TicketCommentService ticketCommentService;
    @MockitoBean
    private TicketAttachmentService ticketAttachmentService;
    @MockitoBean
    private S3Properties s3Properties;
    @MockitoBean
    private TicketSlaAlertService ticketSlaAlertService;
    @MockitoBean
    private DashboardService dashboardService;
    @MockitoBean
    private IncidentService incidentService;
    @MockitoBean
    private IncidentContainmentCopilotService incidentContainmentCopilotService;
    @MockitoBean
    private IncidentRealtimeService incidentRealtimeService;
    @MockitoBean
    private UserDetailsService userDetailsService;
    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void shouldExposeDocumentedEndpointsAndBearerAuthentication() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("OpsPilot API"))
                .andExpect(jsonPath("$.info.version").value("v1"))
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.type").value("http"))
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
                .andExpect(jsonPath("$.components.schemas.ProblemDetail.properties.code").exists())
                .andExpect(jsonPath("$.components.schemas.ProblemDetail.properties.errors.type")
                        .value("array"))
                .andExpect(jsonPath("$.components.schemas.ProblemDetail.properties.errors.items.properties.field")
                        .exists())
                .andExpect(jsonPath("$.components.schemas.ProblemDetail.properties.errorId.format")
                        .value("uuid"))
                .andExpect(jsonPath("$.paths['/api/v1/auth/login'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/auth/login'].post.security").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/v1/auth/activate'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/auth/activate'].post.security").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/v1/auth/me'].get.security[0].bearerAuth").isArray())
                .andExpect(jsonPath("$.paths['/api/v1/organizations'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/organizations'].post.security").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/v1/organizations/me'].get.security[0].bearerAuth").isArray())
                .andExpect(jsonPath("$.paths['/api/v1/organizations/me'].patch.security[0].bearerAuth").isArray())
                .andExpect(jsonPath("$.paths['/api/v1/organizations/me'].patch.requestBody.content['application/json'].schema['$ref']")
                        .value("#/components/schemas/UpdateOrganizationRequest"))
                .andExpect(jsonPath("$.paths['/api/v1/users'].post.security[0].bearerAuth").isArray())
                .andExpect(jsonPath("$.paths['/api/v1/users'].get.security[0].bearerAuth").isArray())
                .andExpect(jsonPath("$.paths['/api/v1/users'].get.responses['200'].content['*/*'].schema.type")
                        .value("array"))
                .andExpect(jsonPath("$.paths['/api/v1/teams'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/teams'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/teams'].post.requestBody.content['application/json'].schema['$ref']")
                        .value("#/components/schemas/TeamRequest"))
                .andExpect(jsonPath("$.paths['/api/v1/teams'].post.responses['201'].content['*/*'].schema['$ref']")
                        .value("#/components/schemas/TeamResponse"))
                .andExpect(jsonPath("$.paths['/api/v1/teams/{teamId}'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/teams/{teamId}'].get.parameters[0].name").value("teamId"))
                .andExpect(jsonPath("$.paths['/api/v1/teams/{teamId}'].get.parameters[0].in").value("path"))
                .andExpect(jsonPath("$.paths['/api/v1/teams/{teamId}'].put").exists())
                .andExpect(jsonPath("$.paths['/api/v1/teams/{teamId}'].delete").exists())
                .andExpect(jsonPath("$.paths['/api/v1/teams/{teamId}/members'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/teams/{teamId}/members'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/teams/{teamId}/members/{userId}'].delete").exists())
                .andExpect(jsonPath("$.paths['/api/v1/services'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/services'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/services'].post.requestBody.content['application/json'].schema['$ref']")
                        .value("#/components/schemas/ManagedServiceRequest"))
                .andExpect(jsonPath("$.paths['/api/v1/services/{serviceId}'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/services/{serviceId}'].put").exists())
                .andExpect(jsonPath("$.paths['/api/v1/services/{serviceId}'].delete").exists())
                .andExpect(jsonPath("$.paths['/api/v1/services/{serviceId}/status'].patch").exists())
                .andExpect(jsonPath("$.paths['/api/v1/services/{serviceId}/status'].patch.requestBody.content['application/json'].schema['$ref']")
                        .value("#/components/schemas/ManagedServiceStatusRequest"))
                .andExpect(jsonPath("$.paths['/api/v1/services/{serviceId}/status'].patch.security[0].bearerAuth").isArray())
                .andExpect(jsonPath("$.paths['/api/v1/sla-policies'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/sla-policies'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/sla-policies'].post.requestBody.content['application/json'].schema['$ref']")
                        .value("#/components/schemas/SlaPolicyRequest"))
                .andExpect(jsonPath("$.paths['/api/v1/sla-policies/{slaPolicyId}'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/sla-policies/{slaPolicyId}'].put").exists())
                .andExpect(jsonPath("$.paths['/api/v1/sla-policies/{slaPolicyId}'].delete").exists())
                .andExpect(jsonPath("$.paths['/api/v1/sla-policies/{slaPolicyId}'].get.parameters[0].name")
                        .value("slaPolicyId"))
                .andExpect(jsonPath("$.paths['/api/v1/sla-policies/{slaPolicyId}'].put.security[0].bearerAuth")
                        .isArray())
                .andExpect(jsonPath("$.paths['/api/v1/tickets'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/tickets'].post.requestBody.content['application/json'].schema['$ref']")
                        .value("#/components/schemas/CreateTicketRequest"))
                .andExpect(jsonPath("$.paths['/api/v1/tickets'].post.responses['201'].content['*/*'].schema['$ref']")
                        .value("#/components/schemas/TicketResponse"))
                .andExpect(jsonPath("$.paths['/api/v1/tickets'].post.security[0].bearerAuth").isArray())
                .andExpect(jsonPath("$.paths['/api/v1/tickets'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}'].put").exists())
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/history'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/history'].get.parameters[0].name")
                        .value("ticketId"))
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/history'].get.responses['200'].content['*/*'].schema.type")
                        .value("array"))
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/history'].get.responses['200'].content['*/*'].schema.items['$ref']")
                        .value("#/components/schemas/TicketHistoryResponse"))
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/history'].get.security[0].bearerAuth")
                        .isArray())
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/comments'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/comments'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/comments'].post.requestBody.content['application/json'].schema['$ref']")
                        .value("#/components/schemas/TicketCommentRequest"))
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/comments'].post.responses['201'].content['*/*'].schema['$ref']")
                        .value("#/components/schemas/TicketCommentResponse"))
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/comments'].get.responses['200'].content['*/*'].schema.items['$ref']")
                        .value("#/components/schemas/TicketCommentResponse"))
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/comments'].get.security[0].bearerAuth")
                        .isArray())
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/attachments'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/attachments'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/attachments'].post.tags[0]")
                        .value("Ticket Attachments"))
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/attachments'].post.requestBody.content['application/json'].schema['$ref']")
                        .value("#/components/schemas/RequestUploadAttachmentRequest"))
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/attachments'].post.responses['201'].content['*/*'].schema['$ref']")
                        .value("#/components/schemas/PresignedUploadResponse"))
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/attachments'].post.security[0].bearerAuth")
                        .isArray())
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/attachments'].get.responses['200'].content['*/*'].schema.items['$ref']")
                        .value("#/components/schemas/TicketAttachmentResponse"))
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/attachments'].get.security[0].bearerAuth")
                        .isArray())
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/attachments/{attachmentId}/confirm'].post.responses['204']")
                        .exists())
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/attachments/{attachmentId}/confirm'].post.responses['409']")
                        .exists())
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/attachments/{attachmentId}/confirm'].post.security[0].bearerAuth")
                        .isArray())
                .andExpect(jsonPath("$.paths['/api/v1/features'].get.security[0].bearerAuth").isArray())
                .andExpect(jsonPath("$.paths['/api/v1/features'].get.responses['200'].content['*/*'].schema['$ref']")
                        .value("#/components/schemas/FeaturesResponse"))
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/priority'].patch").exists())
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/resolve'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/resolve'].post.summary")
                        .value("Resolve ticket"))
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/resolve'].post.parameters[0].name")
                        .value("ticketId"))
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/resolve'].post.requestBody.content['application/json'].schema['$ref']")
                        .value("#/components/schemas/ResolveTicketRequest"))
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/resolve'].post.responses['200'].content['*/*'].schema['$ref']")
                        .value("#/components/schemas/TicketResponse"))
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/resolve'].post.responses['400']['$ref']")
                        .value("#/components/responses/BadRequest"))
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/resolve'].post.responses['409']['$ref']")
                        .value("#/components/responses/Conflict"))
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/resolve'].post.security[0].bearerAuth")
                        .isArray())
                .andExpect(jsonPath("$.components.schemas.ResolveTicketRequest.required[0]")
                        .value("resolutionDescription"))
                .andExpect(jsonPath("$.components.schemas.ResolveTicketRequest.properties.resolutionDescription.example")
                        .value("Restarted the payment worker and confirmed transaction processing"))
                .andExpect(jsonPath("$.components.schemas.TicketResponse.properties.resolutionDescription")
                        .exists())
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/status'].patch").exists())
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/assignee'].patch").exists())
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/team'].patch").exists())
                .andExpect(jsonPath("$.paths['/api/v1/incidents'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/incidents/{id}'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/incidents/{id}/containment'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/incidents/{id}/containment/recommendations'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/incidents/{id}/confirm'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/incidents/{id}/reject'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/incidents/{id}/status'].patch").exists())
                .andExpect(jsonPath("$.paths['/api/v1/incidents/{id}/severity'].patch").exists())
                .andExpect(jsonPath("$.paths['/api/v1/incidents/{id}/tickets'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/incidents/{id}/tickets/{ticketId}'].delete").exists())
                .andExpect(jsonPath("$.paths['/api/v1/incidents/{id}/history'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/incidents/stream'].get.security[0].bearerAuth").isArray())
                .andExpect(jsonPath("$.paths['/api/v1/sla-alerts'].get.summary")
                        .value("List SLA alerts"))
                .andExpect(jsonPath("$.paths['/api/v1/sla-alerts'].get.security[0].bearerAuth")
                        .isArray())
                .andExpect(jsonPath("$.paths['/api/v1/sla-alerts'].get.parameters[*].name")
                        .value(hasItems("page", "size", "sort")))
                .andExpect(jsonPath("$.paths['/api/v1/sla-alerts'].get.responses['403']['$ref']")
                        .value("#/components/responses/Forbidden"))
                .andExpect(jsonPath("$.paths['/api/v1/sla-alerts/{alertId}'].get.parameters[0].name")
                        .value("alertId"))
                .andExpect(jsonPath("$.paths['/api/v1/sla-alerts/{alertId}'].get.responses['404']['$ref']")
                        .value("#/components/responses/NotFound"))
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/sla-alerts'].get.summary")
                        .value("List ticket SLA alerts"))
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/sla-alerts'].get.parameters[*].name")
                        .value(hasItems("ticketId", "page", "size", "sort")))
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/sla-alerts'].get.security[0].bearerAuth")
                        .isArray())
                .andExpect(jsonPath("$.paths['/api/v1/tickets/{ticketId}/sla-alerts'].get.responses['403']['$ref']")
                        .value("#/components/responses/Forbidden"))
                .andExpect(jsonPath("$.paths['/api/v1/dashboard/overview'].get.summary")
                        .value("Get the ticket overview"))
                .andExpect(jsonPath("$.paths['/api/v1/dashboard/overview'].get.security[0].bearerAuth")
                        .isArray())
                .andExpect(jsonPath("$.paths['/api/v1/dashboard/overview'].get.parameters[*].name")
                        .value(hasItems("from", "to", "teamId", "priority")))
                .andExpect(jsonPath("$.paths['/api/v1/dashboard/overview'].get.parameters[?(@.name == 'from')].schema.format")
                        .value("date"))
                .andExpect(jsonPath("$.paths['/api/v1/dashboard/overview'].get.responses['200'].content['*/*'].schema['$ref']")
                        .value("#/components/schemas/DashboardOverviewResponse"))
                .andExpect(jsonPath("$.paths['/api/v1/dashboard/overview'].get.responses['400'].description")
                        .value("Invalid date range or query parameter"))
                .andExpect(jsonPath("$.paths['/api/v1/dashboard/overview'].get.responses['401']['$ref']")
                        .value("#/components/responses/Unauthorized"))
                .andExpect(jsonPath("$.paths['/api/v1/dashboard/overview'].get.responses['403']['$ref']")
                        .value("#/components/responses/Forbidden"))
                .andExpect(jsonPath("$.paths['/api/v1/dashboard/overview'].get.responses['404']['$ref']")
                        .value("#/components/responses/NotFound"))
                .andExpect(jsonPath("$.paths['/api/v1/dashboard/sla'].get.summary")
                        .value("Get SLA compliance indicators"))
                .andExpect(jsonPath("$.paths['/api/v1/dashboard/sla'].get.parameters[*].name")
                        .value(hasItems("from", "to", "teamId", "priority")))
                .andExpect(jsonPath("$.paths['/api/v1/dashboard/sla'].get.responses['200'].content['*/*'].schema['$ref']")
                        .value("#/components/schemas/DashboardSlaResponse"))
                .andExpect(jsonPath("$.paths['/api/v1/dashboard/teams'].get.summary")
                        .value("Get team performance indicators"))
                .andExpect(jsonPath("$.paths['/api/v1/dashboard/teams'].get.responses['200'].content['*/*'].schema['$ref']")
                        .value("#/components/schemas/DashboardTeamsResponse"))
                .andExpect(jsonPath("$.paths['/api/v1/dashboard/trends'].get.summary")
                        .value("Get daily ticket trends"))
                .andExpect(jsonPath("$.paths['/api/v1/dashboard/trends'].get.responses['200'].content['*/*'].schema['$ref']")
                        .value("#/components/schemas/DashboardTrendsResponse"))
                .andExpect(jsonPath("$.components.schemas.DashboardOverviewResponse.properties.resolutionSlaCompliancePercent.description")
                        .exists())
                .andExpect(jsonPath("$.components.schemas.DashboardSlaResponse.properties.firstResponseCompliancePercent.description")
                        .exists())
                .andExpect(jsonPath("$.components.schemas.TeamMetrics.properties.teamId.description")
                        .exists())
                .andExpect(jsonPath("$.components.schemas.DailyTrend.properties.day.format")
                        .value("date"))
                .andExpect(jsonPath("$.components.schemas.TicketSlaAlertResponse.description")
                        .value("Persisted SLA notification for a ticket"))
                .andExpect(jsonPath("$.components.schemas.TicketSlaAlertResponse.properties.status.enum")
                        .value(hasItems("PENDING", "DELIVERED", "SKIPPED", "FAILED")))
                .andExpect(jsonPath("$.components.schemas.TicketSlaAlertResponse.properties.failureReason")
                        .doesNotExist());
    }

    @Test
    void shouldExposeSwaggerUiWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/swagger-ui.html"))
                .andExpect(status().is3xxRedirection());
    }
}
