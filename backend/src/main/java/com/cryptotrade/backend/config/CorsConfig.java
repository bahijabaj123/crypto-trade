package com.cryptotrade.backend.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Arrays;

/**
 * Seuls les sites listes dans app.cors.origins peuvent appeler l'API depuis un navigateur.
 *  - en local (par defaut) : http://localhost:*
 *  - en ligne : variable Render CORS_ORIGINS = https://tradelab-infini1.vercel.app (plusieurs : separes par une virgule)
 */
@Configuration
public class CorsConfig implements WebMvcConfigurer {

  private final String[] origines;

  public CorsConfig(@Value("${app.cors.origins:http://localhost:*}") String origines) {
    this.origines = Arrays.stream(origines.split(","))
        .map(String::trim).filter(o -> !o.isEmpty()).toArray(String[]::new);
  }

  @Override
  public void addCorsMappings(CorsRegistry registry) {
    registry.addMapping("/**")
      .allowedOriginPatterns(origines)
      .allowedMethods("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS")
      .allowedHeaders("*")
      .maxAge(3600);
  }
}
