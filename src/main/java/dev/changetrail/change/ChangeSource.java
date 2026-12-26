package dev.changetrail.change;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Supplies the changed files that start an impact analysis.
 */
public interface ChangeSource {

    /**
     * Separates analyzable Java files, other files, and deletions before ignore rules are
     * applied.
     *
     * @param projectRoot the directory to which change paths are relative
     * @return the categorized changes as normalized absolute paths
     * @throws IllegalArgumentException if an explicit path does not name a regular file
     * @throws IOException if the change source cannot be read
     */
    ChangeSet getChangedFiles(Path projectRoot) throws IOException;
}
