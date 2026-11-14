package io.github.michael1297.twinbybot.review;

import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import lombok.RequiredArgsConstructor;

import io.github.michael1297.twinbybot.ai.AiClient;
import io.github.michael1297.twinbybot.chat.Conversation;
import io.github.michael1297.twinbybot.chat.ConversationRepository;
import io.github.michael1297.twinbybot.chat.DraftRepository;
import io.github.michael1297.twinbybot.policy.PolicyEngine;
import io.github.michael1297.twinbybot.profile.Decision;
import io.github.michael1297.twinbybot.profile.DecisionRepository;
import io.github.michael1297.twinbybot.profile.Profile;
import io.github.michael1297.twinbybot.profile.ProfileRepository;

/** Read-only view of what the bot decided, plus resume after a stop. */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ReviewController {

    public record DecisionView(long id, long profileId, String name, Integer age, String verdict, int score, String reasons,
            String redFlags, String source, boolean executed, Instant createdAt) {
    }

    /** A stored profile with every decision on it, newest first; matchedAt is set once its chat is a match. */
    public record ProfileView(long id, String name, Integer age, String bio, String rawText, Instant firstSeen,
            String peerName, Instant matchedAt, List<DecisionView> decisions) {
    }

    public record DraftView(long id, String peerName, String text, boolean handoff, String handoffReason,
            Instant createdAt) {
    }

    /** Copilot vs auto-swipe is the phone's switch, so it is not here; the phone shows it in its status line. */
    public record StatusView(String pauseReason, Instant pausedUntil, long autoLikesToday, int maxAutoLikesPerDay,
            String aiProvider, boolean aiConfigured, String model, String chatModel, String aiPause) {
    }

    private final DecisionRepository decisions;
    private final DraftRepository drafts;
    private final ProfileRepository profiles;
    private final ConversationRepository conversations;
    private final PolicyEngine policy;
    private final AiClient ai;

    @GetMapping("/decisions")
    public List<DecisionView> decisions(@RequestParam(defaultValue = "50") int limit) {
        return decisions.findRecent(PageRequest.of(0, Math.min(limit, 500))).stream()
                .map(d -> view(d, d.getProfile()))
                .toList();
    }

    @GetMapping("/profiles/{id}")
    public ProfileView profile(@PathVariable long id) {
        Profile p = profiles.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No profile " + id));
        Conversation chat = conversations.findFirstByProfileIdOrderByLastSeenAtDesc(id).orElse(null);
        return new ProfileView(p.getId(), p.getName(), p.getAge(), p.getBio(), p.getRawText(), p.getFirstSeen(),
                chat == null ? null : chat.getPeerName(), chat == null ? null : chat.getMatchedAt(),
                decisions.findByProfileIdOrderByCreatedAtDesc(id).stream().map(d -> view(d, p)).toList());
    }

    /** The profile is passed in: outside a transaction a decision's own lazy profile cannot be read. */
    private static DecisionView view(Decision d, Profile p) {
        return new DecisionView(d.getId(), p.getId(), p.getName(), p.getAge(), d.getVerdict().name(), d.getScore(),
                d.getReasons(), d.getRedFlags(), d.getSource().name(), d.isExecuted(), d.getCreatedAt());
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
        return new StatusView(
                pause.map(PolicyEngine.Pause::reason).orElse(null),
                pause.map(PolicyEngine.Pause::until).orElse(null),
                policy.autoLikesToday(), policy.maxAutoLikesPerDay(), ai.provider(), ai.isConfigured(), ai.model(),
                ai.chatModel(), ai.pause().orElse(null));
    }

    @PostMapping("/resume")
    public StatusView resume() {
        policy.resume();
        return status();
    }
}
