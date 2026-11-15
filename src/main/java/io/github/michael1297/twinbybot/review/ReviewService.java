package io.github.michael1297.twinbybot.review;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;

import io.github.michael1297.twinbybot.ai.AiClient;
import io.github.michael1297.twinbybot.chat.Conversation;
import io.github.michael1297.twinbybot.chat.ConversationRepository;
import io.github.michael1297.twinbybot.chat.DraftRepository;
import io.github.michael1297.twinbybot.policy.PolicyEngine;
import io.github.michael1297.twinbybot.profile.Decision;
import io.github.michael1297.twinbybot.profile.DecisionRepository;
import io.github.michael1297.twinbybot.profile.Profile;
import io.github.michael1297.twinbybot.profile.ProfileExtractor;
import io.github.michael1297.twinbybot.profile.ProfileRepository;

/** What the bot decided and drafted, and its state: for the web pages and the phone's status call. */
@Service
@RequiredArgsConstructor
public class ReviewService {

    public record DecisionView(long id, long profileId, String name, Integer age, String verdict, int score,
            String reasons, String redFlags, String source, boolean executed, Instant createdAt) {
    }

    public record DraftView(long id, String peerName, String text, boolean handoff, String handoffReason,
            Instant createdAt) {
    }

    /** A stored profile with every decision on it, newest first; matchedAt is set once its chat is a match. */
    public record ProfileView(long id, String name, Integer age, String bio, String rawText, Instant firstSeen,
            String peerName, Instant matchedAt, List<DecisionView> decisions) {
    }

    /**
     * Copilot vs auto-swipe is the phone's switch, so it is not here; the phone shows it in its status line.
     * {@code chatProvider} is the provider of chat drafts, the same as {@code aiProvider} unless set apart;
     * {@code chatConfigured} says whether it has a key.
     */
    public record StatusView(String pauseReason, Instant pausedUntil, long autoLikesToday, int maxAutoLikesPerDay,
            String aiProvider, boolean aiConfigured, String model, String chatProvider, boolean chatConfigured,
            String chatModel, String aiPause) {
    }

    private final DecisionRepository decisions;
    private final DraftRepository drafts;
    private final ProfileRepository profiles;
    private final ConversationRepository conversations;
    private final PolicyEngine policy;
    private final AiClient ai;

    public List<DecisionView> recentDecisions(int limit) {
        return decisions.findRecent(PageRequest.of(0, limit)).stream()
                .map(d -> view(d, d.getProfile()))
                .toList();
    }

    public List<DraftView> recentDrafts(int limit) {
        return drafts.findRecent(PageRequest.of(0, limit)).stream()
                .map(d -> new DraftView(d.getId(), d.getConversation().getPeerName(), d.getText(), d.isHandoff(),
                        d.getHandoffReason(), d.getCreatedAt()))
                .toList();
    }

    public Optional<ProfileView> profile(long id) {
        return profiles.findById(id).map(p -> {
            Conversation chat = conversations.findFirstByProfileIdOrderByLastSeenAtDesc(id).orElse(null);
            // Profiles stored before the extractor read the compatibility button still hold its identifier.
            return new ProfileView(p.getId(), p.getName(), p.getAge(),
                    ProfileExtractor.readable(p.getBio()),
                    ProfileExtractor.readable(p.getRawText()), p.getFirstSeen(),
                    chat == null ? null : chat.getPeerName(), chat == null ? null : chat.getMatchedAt(),
                    decisions.findByProfileIdOrderByCreatedAtDesc(id).stream().map(d -> view(d, p)).toList());
        });
    }

    public StatusView status() {
        var pause = policy.currentPause();
        return new StatusView(
                pause.map(PolicyEngine.Pause::reason).orElse(null),
                pause.map(PolicyEngine.Pause::until).orElse(null),
                policy.autoLikesToday(), policy.maxAutoLikesPerDay(), ai.provider(), ai.isConfigured(), ai.model(),
                ai.chatProvider(), ai.isChatConfigured(), ai.chatModel(), ai.pause().orElse(null));
    }

    public void resume() {
        policy.resume();
    }

    /** The profile is passed in: outside a transaction a decision's own lazy profile cannot be read. */
    private static DecisionView view(Decision d, Profile p) {
        return new DecisionView(d.getId(), p.getId(), p.getName(), p.getAge(), d.getVerdict().name(), d.getScore(),
                d.getReasons(), d.getRedFlags(), d.getSource().name(), d.isExecuted(), d.getCreatedAt());
    }
}
