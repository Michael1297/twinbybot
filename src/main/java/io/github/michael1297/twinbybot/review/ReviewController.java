package io.github.michael1297.twinbybot.review;

import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.github.michael1297.twinbybot.ai.OpenAiClient;
import io.github.michael1297.twinbybot.chat.DraftRepository;
import io.github.michael1297.twinbybot.policy.PolicyEngine;
import io.github.michael1297.twinbybot.profile.DecisionRepository;

/** Read-only view of what the bot decided, plus resume after a stop. */
@RestController
@RequestMapping("/api/v1")
public class ReviewController {

    public record DecisionView(long id, String name, Integer age, String verdict, int score, String reasons,
            String redFlags, String source, boolean executed, Instant createdAt) {
    }

    public record DraftView(long id, String peerName, String text, boolean handoff, String handoffReason,
            Instant createdAt) {
    }

    public record StatusView(String mode, String pauseReason, Instant pausedUntil, long autoLikesToday,
            boolean openAiConfigured, String model) {
    }

    private final DecisionRepository decisions;
    private final DraftRepository drafts;
    private final PolicyEngine policy;
    private final OpenAiClient openAi;

    public ReviewController(DecisionRepository decisions, DraftRepository drafts, PolicyEngine policy,
            OpenAiClient openAi) {
        this.decisions = decisions;
        this.drafts = drafts;
        this.policy = policy;
        this.openAi = openAi;
    }

    @GetMapping("/decisions")
    public List<DecisionView> decisions(@RequestParam(defaultValue = "50") int limit) {
        return decisions.findRecent(PageRequest.of(0, Math.min(limit, 500))).stream()
                .map(d -> new DecisionView(d.getId(), d.getProfile().getName(), d.getProfile().getAge(),
                        d.getVerdict().name(), d.getScore(), d.getReasons(), d.getRedFlags(), d.getSource().name(),
                        d.isExecuted(), d.getCreatedAt()))
                .toList();
    }

    @GetMapping("/drafts")
    public List<DraftView> drafts(@RequestParam(defaultValue = "50") int limit) {
        return drafts.findRecent(PageRequest.of(0, Math.min(limit, 500))).stream()
                .map(d -> new DraftView(d.getId(), d.getConversation().getPeerName(), d.getText(), d.isHandoff(),
                        d.getHandoffReason(), d.getCreatedAt()))
                .toList();
    }

    @GetMapping("/status")
    public StatusView status() {
        var pause = policy.currentPause();
        return new StatusView(policy.autoLikeEnabled() ? "auto-like" : "copilot",
                pause.map(PolicyEngine.Pause::reason).orElse(null),
                pause.map(PolicyEngine.Pause::until).orElse(null),
                policy.autoLikesToday(), openAi.isConfigured(), openAi.model());
    }

    @PostMapping("/resume")
    public StatusView resume() {
        policy.resume();
        return status();
    }
}
