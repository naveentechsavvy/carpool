package com.carpooling.controller;

import com.carpooling.config.AppProperties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Terms of Service and Privacy Policy as public web pages (linked from the app's sign-up screen, the About page
 * and the store listings). The text lives in resources/legal; company details and refund rules come from settings,
 * so the pages always match what the server enforces.
 */
@RestController
@Tag(name = "Legal")
public class LegalController {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{(\\w+)}}");

    private final AppProperties props;

    public LegalController(AppProperties props) {
        this.props = props;
    }

    @GetMapping(value = "/legal/terms", produces = MediaType.TEXT_HTML_VALUE)
    @Operation(summary = "Terms of Service (HTML page)")
    public ResponseEntity<String> terms() throws IOException {
        return page("Terms of Service", "legal/terms.html");
    }

    @GetMapping(value = "/legal/privacy", produces = MediaType.TEXT_HTML_VALUE)
    @Operation(summary = "Privacy Policy (HTML page)")
    public ResponseEntity<String> privacy() throws IOException {
        return page("Privacy Policy", "legal/privacy.html");
    }

    private ResponseEntity<String> page(String title, String bodyFile) throws IOException {
        String layout = read("legal/layout.html").replace("{{body}}", read(bodyFile));
        String html = fill(layout, values(title));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofHours(1)))
                .contentType(new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8))
                .body(html);
    }

    private Map<String, String> values(String title) {
        AppProperties.Legal legal = props.legal();
        AppProperties.Booking booking = props.booking();
        return Map.ofEntries(
                Map.entry("title", title),
                Map.entry("appName", props.name()),
                Map.entry("version", legal.termsVersion()),
                Map.entry("effectiveDate", legal.effectiveDate()),
                Map.entry("companyName", legal.companyName()),
                Map.entry("address", legal.address()),
                Map.entry("supportEmail", legal.supportEmail()),
                Map.entry("grievanceOfficer", legal.grievanceOfficer()),
                Map.entry("grievanceEmail", legal.grievanceEmail()),
                Map.entry("city", legal.jurisdictionCity()),
                Map.entry("fullRefundHours", String.valueOf(booking.fullRefundHoursBefore())),
                Map.entry("partialRefundHours", String.valueOf(booking.partialRefundHoursBefore())),
                Map.entry("partialRefundPercent", String.valueOf(booking.partialRefundPercent())));
    }

    /** Replaces {{name}} with the HTML-escaped value. A "[placeholder]" not yet set is highlighted so it gets noticed. */
    static String fill(String template, Map<String, String> values) {
        Matcher m = PLACEHOLDER.matcher(template);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String value = values.get(m.group(1));
            if (value == null) {
                throw new IllegalStateException("No value for {{" + m.group(1) + "}} in the legal pages");
            }
            String escaped = HtmlUtils.htmlEscape(value);
            boolean unset = value.startsWith("[") && value.endsWith("]") && !m.group(1).equals("title");
            m.appendReplacement(out, Matcher.quoteReplacement(unset ? "<mark>" + escaped + "</mark>" : escaped));
        }
        m.appendTail(out);
        return out.toString();
    }

    private static String read(String path) throws IOException {
        return new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8);
    }
}
