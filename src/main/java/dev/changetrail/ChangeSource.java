package dev.changetrail;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

public interface ChangeSource {

    // Returns changed files as normalized absolute paths.
    List<Path> getChangedFiles(Path projectRoot) throws IOException;
}
