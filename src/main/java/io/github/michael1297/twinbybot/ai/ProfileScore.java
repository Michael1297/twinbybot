package io.github.michael1297.twinbybot.ai;

import java.util.List;

import io.github.michael1297.twinbybot.profile.Decision;
import io.github.michael1297.twinbybot.profile.Verdict;

public record ProfileScore(Verdict verdict, int score, List<String> reasons, List<String> redFlags,
        Decision.Source source) {
}
