package io.github.michael1297.twinbybot.review;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import lombok.RequiredArgsConstructor;

/**
 * The web pages (Thymeleaf templates in resources/templates), behind the form login of
 * {@link io.github.michael1297.twinbybot.config.SecurityConfig}: stats at /, one stored profile at /profiles/{id}.
 */
@Controller
@RequiredArgsConstructor
public class WebController {

    static final List<Integer> PERIODS = List.of(7, 14, 30, 90);
    static final int RECENT_DECISIONS = 20;
    static final int RECENT_DRAFTS = 8;

    private final ReviewService review;
    private final StatsService stats;

    @GetMapping("/")
    public String dashboard(@RequestParam(defaultValue = "14") int days, Model model) {
        int period = period(days);
        StatsService.Stats s = stats.stats(period);
        List<StatsService.Day> newestFirst = new ArrayList<>(s.days());
        Collections.reverse(newestFirst);
        model.addAttribute("days", period)
                .addAttribute("periods", PERIODS)
                .addAttribute("stats", s)
                .addAttribute("today", newestFirst.get(0))
                .addAttribute("daysNewestFirst", newestFirst)
                // The bar charts are drawn in the browser (hover tips, real width); they get only their numbers.
                .addAttribute("chart", Map.of("days", s.days(), "histogram", s.scoreHistogram()))
                .addAttribute("status", review.status())
                .addAttribute("decisions", review.recentDecisions(RECENT_DECISIONS))
                .addAttribute("drafts", review.recentDrafts(RECENT_DRAFTS));
        return "dashboard";
    }

    @GetMapping("/profiles/{id}")
    public String profile(@PathVariable long id, Model model) {
        model.addAttribute("profile", review.profile(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No profile " + id)));
        return "profile";
    }

    @PostMapping("/resume")
    public String resume(@RequestParam(defaultValue = "14") int days) {
        review.resume();
        return "redirect:/?days=" + period(days);
    }

    @GetMapping("/login")
    public String login() {
        return "login";
    }

    private static int period(int days) {
        return Math.max(1, Math.min(days, 90));
    }
}
