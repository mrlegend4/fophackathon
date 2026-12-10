package com.commitwise.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * CORS for the /api/** surface. Allowed origins come from the
 * COMMITWISE_ALLOWED_ORIGINS environment variable (comma-separated exact
 * origins, whitespace trimmed, empty entries ignored) so the deployed
 * Vercel domain can be allow-listed without a code change. When the
 * variable is absent the safe local-development default applies:
 * http://localhost:3000 only.
 *
 * <p>Exact origins only — never a wildcard and never a pattern such as
 * *.vercel.app: every preview domain must be listed explicitly. CORS is
 * a browser mechanism, not authentication: it cannot stop non-browser
 * clients (curl, Postman) from calling the API. See CLAUDE.md and
 * DEPLOYMENT.md for the demo-auth caveat.</p>
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    static final String DEFAULT_ORIGIN = "http://localhost:3000";

    private final String allowedOriginsRaw;

    public WebConfig(
            @Value("${commitwise.allowed-origins:}") String allowedOriginsRaw) {
        this.allowedOriginsRaw = allowedOriginsRaw;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins(parseOrigins())
                .allowedMethods("GET", "POST", "PUT", "DELETE")
                .allowedHeaders("*");
    }

    /**
     * Splits the configured comma-separated origin list. Plain array
     * processing (no Collections, per the project constraint); entries
     * are trimmed and blank ones dropped. An absent or entirely blank
     * configuration falls back to the localhost dev default.
     */
    String[] parseOrigins() {
        if (allowedOriginsRaw == null || allowedOriginsRaw.isBlank()) {
            return new String[] {DEFAULT_ORIGIN};
        }
        String[] parts = allowedOriginsRaw.split(",");
        int count = 0;
        String[] trimmed = new String[parts.length];
        for (int i = 0; i < parts.length; i++) {
            String origin = parts[i].trim();
            if (!origin.isEmpty()) {
                trimmed[count++] = origin;
            }
        }
        if (count == 0) {
            return new String[] {DEFAULT_ORIGIN};
        }
        String[] exact = new String[count];
        System.arraycopy(trimmed, 0, exact, 0, count);
        return exact;
    }
}
