package io.github.michael1297.twinbybot.text;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import lombok.experimental.UtilityClass;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.core.LowerCaseFilterFactory;
import org.apache.lucene.analysis.custom.CustomAnalyzer;
import org.apache.lucene.analysis.en.EnglishPossessiveFilterFactory;
import org.apache.lucene.analysis.en.PorterStemFilterFactory;
import org.apache.lucene.analysis.snowball.SnowballPorterFilterFactory;
import org.apache.lucene.analysis.standard.StandardTokenizerFactory;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;

/**
 * Words of a text reduced to their stems by Lucene's analyzers, Russian and English: "детей" and "дети" both give
 * "дет", "Дубае" and "Дубай" — "дуба", "subscriptions" and "subscription" — "subscript". Lets a phrase be found in
 * free text in any word form, and only as whole words ("кот" is not found in "который").
 */
@UtilityClass
public final class Stems {

    private static final Analyzer RUSSIAN_ENGLISH = russianEnglish();

    private static Analyzer russianEnglish() {
        try {
            return CustomAnalyzer.builder()
                    .withTokenizer(StandardTokenizerFactory.class)
                    .addTokenFilter(LowerCaseFilterFactory.class)
                    .addTokenFilter(SnowballPorterFilterFactory.class, "language", "Russian")
                    .whenTerm(Stems::hasLatin)
                    .addTokenFilter(EnglishPossessiveFilterFactory.class)
                    .addTokenFilter(PorterStemFilterFactory.class)
                    .endwhen()
                    .build();
        } catch (IOException e) {
            // These factories load no resources.
            throw new UncheckedIOException(e);
        }
    }

    private static boolean hasLatin(CharSequence term) {
        return term.codePoints().anyMatch(c -> Character.UnicodeScript.of(c) == Character.UnicodeScript.LATIN);
    }

    /** The text's word stems in order, Russian and English words stemmed; "ё" is read as "е". */
    public static List<String> of(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        List<String> stems = new ArrayList<>();
        try (TokenStream tokens = RUSSIAN_ENGLISH.tokenStream("", text.replace('ё', 'е').replace('Ё', 'Е'))) {
            CharTermAttribute term = tokens.addAttribute(CharTermAttribute.class);
            tokens.reset();
            while (tokens.incrementToken()) {
                stems.add(term.toString());
            }
            tokens.end();
        } catch (IOException e) {
            // Reading a String does not fail.
            throw new UncheckedIOException(e);
        }
        return stems;
    }

    /** Whether the text's stems hold the phrase's stems as consecutive words; false for an empty phrase. */
    public static boolean containsPhrase(List<String> text, List<String> phrase) {
        return !phrase.isEmpty() && Collections.indexOfSubList(text, phrase) >= 0;
    }
}
