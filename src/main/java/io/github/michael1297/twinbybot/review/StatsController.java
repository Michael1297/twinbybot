package io.github.michael1297.twinbybot.review;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;

/** Aggregated numbers for the web page at /; same X-Device-Token as the rest of /api. */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class StatsController {

    private final StatsService stats;

    @GetMapping("/stats")
    public StatsService.Stats stats(@RequestParam(defaultValue = "14") int days) {
        return stats.stats(Math.max(1, Math.min(days, 90)));
    }
}
