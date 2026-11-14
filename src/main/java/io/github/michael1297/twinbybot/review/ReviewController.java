package io.github.michael1297.twinbybot.review;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;

/** The phone's view of the bot's state, plus resume after a stop. The web pages are {@link WebController}. */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ReviewController {

    private final ReviewService review;

    @GetMapping("/status")
    public ReviewService.StatusView status() {
        return review.status();
    }

    @PostMapping("/resume")
    public ReviewService.StatusView resume() {
        review.resume();
        return review.status();
    }
}
