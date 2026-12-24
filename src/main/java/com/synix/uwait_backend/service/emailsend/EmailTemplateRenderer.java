package com.synix.uwait_backend.service.emailsend;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loads maintainable HTML email templates from classpath:templates/email/
 * and replaces {{key}} placeholders with escaped values.
 */
@Component
public class EmailTemplateRenderer {

    @Value("${app.brand.logo-url:http://localhost:5173/qshopn.png}")
    private String brandLogoUrl;

    @Value("${app.frontend-url:http://localhost:5173}")
    private String frontendUrl;

    private final Map<String, String> cache = new ConcurrentHashMap<>();

    public String render(String templateName, Map<String, ?> variables) {
        String raw = cache.computeIfAbsent(templateName, this::loadTemplate);
        Map<String, Object> merged = new HashMap<>();
        String resolvedLogo = (brandLogoUrl == null || brandLogoUrl.isBlank()
                || brandLogoUrl.contains("localhost") || brandLogoUrl.contains("127.0.0.1"))
                ? "cid:qshopn-logo"
                : brandLogoUrl;
        merged.put("brandLogoUrl", resolvedLogo);
        merged.put("frontendUrl", frontendUrl != null ? frontendUrl : "");
        if (variables != null) {
            merged.putAll(variables);
        }

        String rendered = raw;
        for (Map.Entry<String, Object> entry : merged.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue() != null ? escapeHtml(String.valueOf(entry.getValue())) : "";
            rendered = rendered.replace("{{" + key + "}}", value);
        }
        return rendered;
    }

    public String renderWithRawBlock(String templateName, Map<String, ?> variables, Map<String, String> rawHtmlBlocks) {
        String rendered = render(templateName, variables);
        if (rawHtmlBlocks != null) {
            for (Map.Entry<String, String> entry : rawHtmlBlocks.entrySet()) {
                String value = entry.getValue() != null ? entry.getValue() : "";
                rendered = rendered.replace("{{{" + entry.getKey() + "}}}", value);
            }
        }
        return rendered;
    }

    private String loadTemplate(String templateName) {
        ClassPathResource resource = new ClassPathResource("templates/email/" + templateName);
        try (InputStream is = resource.getInputStream()) {
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load email template: " + templateName, e);
        }
    }

    public static String escapeHtml(String input) {
        if (input == null) return "";
        return input
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}

