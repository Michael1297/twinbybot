package io.github.michael1297.twinbybot.text;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import lombok.experimental.UtilityClass;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.CharArraySet;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.ru.RussianAnalyzer;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;

/**
 * Words of a text reduced to their stems by Lucene's Russian analyzer (Snowball): "детей" and "дети" both give
 * "дет", "Дубае" and "Дубай" — "дуба". Lets a phrase be found in free text in any word form, and only as whole words
 * ("кот" is not found in "который"). Latin words are lower-cased and left as they are.
 */
@UtilityClass
public final class Stems {

    /**
     * No stop words: "не" and "о" carry meaning in short phrases ("не курю", "Дайте о себе знать"). The analyzer is
     * thread-safe.
     */
    private static final Analyzer RUSSIAN = new RussianAnalyzer(CharArraySet.EMPTY_SET);

    /** The text's word stems in order; "ё" is read as "е". */
    public static List<String> of(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        List<String> stems = new ArrayList<>();
        try (TokenStream tokens = RUSSIAN.tokenStream("", text.replace('ё', 'е').replace('Ё', 'Е'))) {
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
