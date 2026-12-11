package com.example.spasalon.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import org.springframework.context.annotation.Configuration;

@Configuration
@OpenAPIDefinition(info = @Info(
        title = "SPA Salon API",
        version = "1.0",
        description = "API информационной системы SPA-салона"))
public class OpenApiConfig {
}
