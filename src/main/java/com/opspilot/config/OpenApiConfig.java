package com.opspilot.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.tags.Tag;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {

    public static final String BEARER_AUTH = "bearerAuth";

    @Bean
    public OpenAPI opsPilotOpenApi() {
        Components components = new Components()
                .addSecuritySchemes(BEARER_AUTH, new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT"))
                .addSchemas("ProblemDetail", problemDetailSchema())
                .addResponses("BadRequest", problemResponse("Invalid request"))
                .addResponses("Unauthorized", new ApiResponse().description("Missing or invalid JWT"))
                .addResponses("Forbidden", problemResponse("The user is not allowed to perform this operation"))
                .addResponses("NotFound", problemResponse("Resource not found"))
                .addResponses("Conflict", problemResponse("Conflict with the current resource state"));

        return new OpenAPI()
                .info(new Info()
                        .title("OpsPilot API")
                        .description("OpsPilot backend API")
                        .version("v1"))
                .components(components)
                .tags(List.of(
                        new Tag().name("Authentication").description("Authentication and the current user's account"),
                        new Tag().name("Organizations").description("Organization creation"),
                        new Tag().name("Users").description("Organization user management"),
                        new Tag().name("Teams").description("Organization team management"),
                        new Tag().name("Team Members").description("Team membership management"),
                        new Tag().name("Managed Services").description("Organization managed service management"),
                        new Tag().name("SLA Policies").description("Organization SLA policy management"),
                        new Tag().name("Dashboard").description("Tenant-scoped management indicators for tickets and SLAs"),
                        new Tag().name("Tickets").description("Organization ticket management"),
                        new Tag().name("Ticket Attachments").description("Ticket file attachments uploaded through presigned URLs. Available only when S3 is enabled"),
                        new Tag().name("Features").description("Optional features enabled in this deployment")
                ));
    }

    private ApiResponse problemResponse(String description) {
        Schema<?> schema = new Schema<>().$ref("#/components/schemas/ProblemDetail");
        MediaType mediaType = new MediaType().schema(schema);

        return new ApiResponse()
                .description(description)
                .content(new Content().addMediaType("application/problem+json", mediaType));
    }

    private Schema<?> problemDetailSchema() {
        Schema<?> fieldErrorSchema = new ObjectSchema()
                .addProperty("field", new StringSchema().example("email"))
                .addProperty("message", new StringSchema()
                        .example("must be a well-formed email address"));

        return new ObjectSchema()
                .addProperty("type", new StringSchema().format("uri").example("about:blank"))
                .addProperty("title", new StringSchema().example("Invalid request"))
                .addProperty("status", new IntegerSchema().format("int32").example(400))
                .addProperty("detail", new StringSchema().example("Validation failed for 1 field"))
                .addProperty("instance", new StringSchema().format("uri").example("/api/v1/teams"))
                .addProperty("code", new StringSchema().example("VALIDATION_FAILED"))
                .addProperty("errors", new ArraySchema().items(fieldErrorSchema))
                .addProperty("errorId", new StringSchema().format("uuid")
                        .description("Support reference returned only for unexpected server errors"));
    }
}
