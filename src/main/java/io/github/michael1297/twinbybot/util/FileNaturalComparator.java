package io.github.michael1297.twinbybot.util;

import java.nio.file.Path;
import java.util.Comparator;
import java.util.Objects;

import net.greypanther.natsort.CaseInsensitiveSimpleNaturalComparator;

/**
 * Orders paths by file name in natural order, ignoring case: {@code dump-2.json} before {@code dump-10.json}. Only
 * the last element of a path is compared, as a listing of one folder shows it. Stateless; use {@link #INSTANCE}.
 */
public final class FileNaturalComparator implements Comparator<Path> {

    public static final FileNaturalComparator INSTANCE = new FileNaturalComparator();

    private static final Comparator<String> NAMES = CaseInsensitiveSimpleNaturalComparator.getInstance();

    private FileNaturalComparator() {
    }

    @Override
    public int compare(Path a, Path b) {
        return NAMES.compare(Objects.toString(a.getFileName(), ""), Objects.toString(b.getFileName(), ""));
    }
}
