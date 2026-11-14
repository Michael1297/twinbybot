package io.github.michael1297.twinbybot.review;

import java.time.Duration;

import org.springframework.core.io.ClassPathResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * The app icon at /favicon.ico, where browsers look on their own for pages without an icon link (JSON from the API
 * and actuator, the error page). The pages themselves link /favicon.svg.
 */
@Controller
public class FaviconController {

    @GetMapping("favicon.ico")
    public ResponseEntity<ClassPathResource> favicon() {
        return ResponseEntity.ok()
                // .cacheControl(CacheControl.maxAge(Duration.ofDays(7)))
                .contentType(MediaType.parseMediaType("image/svg+xml"))
                .body(new ClassPathResource("static/favicon.svg"));
    }
}
