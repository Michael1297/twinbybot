package io.github.michael1297.twinbybot.profile;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import io.github.michael1297.twinbybot.screen.Screen;

/**
 * Pulls name, age and bio out of the feed card's Semantics text.
 * Labels come from the strings shipped in Twinby 2.5.0; they need checking against real dumps from a device.
 */
@Component
public class ProfileExtractor {

    private static final Pattern NAME_AGE =
            Pattern.compile("^(\\p{Lu}[\\p{L}\\- ]{0,30}?),?\\s+(\\d{2})(?:\\s+(?:лет|год|года))?$");
    private static final Pattern AGE_ONLY = Pattern.compile("^(\\d{2})\\s+(?:лет|год|года)$");
    private static final Pattern PERCENT = Pattern.compile("(\\d{1,3})\\s?%");
    private static final Pattern NOISE = Pattern.compile(
            "^(\\d{1,3}\\s?%|\\d+([.,]\\d+)?\\s?км.*|\\d{1,2}:\\d{2}|\\d+/\\d+|[^\\p{L}\\d]+)$");

    private static final Set<String> CHROME = Set.of(
            "лента", "лайки", "чаты", "профиль", "совместимость", "проверка совместимости", "интересы",
            "суперлайк", "поставить суперлайк", "лайк и дизлайк", "назад", "закрыть", "пропустить",
            "не сейчас", "позже", "продолжить", "готово", "профиль верифицирован");

    private static final int FINGERPRINT_BIO_CHARS = 300;

    public Optional<ProfileCard> extract(Screen screen) {
        List<String> lines = screen.lines();
        String name = null;
        Integer age = null;
        int headerIndex = -1;

        for (int i = 0; i < lines.size() && name == null; i++) {
            Matcher m = NAME_AGE.matcher(lines.get(i));
            if (m.matches()) {
                name = m.group(1).strip();
                age = Integer.valueOf(m.group(2));
                headerIndex = i;
            } else if (i + 1 < lines.size() && isNameLike(lines.get(i))) {
                Matcher next = AGE_ONLY.matcher(lines.get(i + 1));
                if (next.matches()) {
                    name = lines.get(i);
                    age = Integer.valueOf(next.group(1));
                    headerIndex = i + 1;
                }
            }
        }
        if (name == null) {
            return Optional.empty();
        }

        List<String> bioLines = new ArrayList<>();
        for (int i = headerIndex + 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (!CHROME.contains(line.toLowerCase(Locale.ROOT)) && !NOISE.matcher(line).matches()) {
                bioLines.add(line);
            }
        }
        String bio = String.join("\n", bioLines);
        String rawText = String.join("\n", lines);
        return Optional.of(new ProfileCard(name, age, bio, compatibility(lines), rawText, fingerprint(name, age, bio)));
    }

    private static boolean isNameLike(String line) {
        return line.length() <= 30 && Character.isUpperCase(line.charAt(0)) && line.chars().noneMatch(Character::isDigit)
                && !CHROME.contains(line.toLowerCase(Locale.ROOT));
    }

    private static Integer compatibility(List<String> lines) {
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).toLowerCase(Locale.ROOT).contains("совместимост")) {
                for (int j = Math.max(0, i - 1); j <= Math.min(lines.size() - 1, i + 1); j++) {
                    Matcher m = PERCENT.matcher(lines.get(j));
                    if (m.find()) {
                        return Integer.valueOf(m.group(1));
                    }
                }
            }
        }
        return null;
    }

    static String fingerprint(String name, Integer age, String bio) {
        String normalizedBio = bio.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").strip();
        if (normalizedBio.length() > FINGERPRINT_BIO_CHARS) {
            normalizedBio = normalizedBio.substring(0, FINGERPRINT_BIO_CHARS);
        }
        String key = name.toLowerCase(Locale.ROOT) + "|" + age + "|" + normalizedBio;
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
