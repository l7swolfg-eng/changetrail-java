package dev.changetrail;

import java.io.IOException;
import java.nio.file.Path;

public interface ChangeSource {

    // Returns categorized changes as normalized absolute paths.
    ChangeSet getChangedFiles(Path projectRoot) throws IOException;
}
