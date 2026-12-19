package dev.changetrail;

import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class ExplicitFileSource implements ChangeSource {

    private final List<String> fileNames;

    public ExplicitFileSource(List<String> fileNames) {
        this.fileNames = List.copyOf(fileNames);
    }

    @Override
    public List<Path> getChangedFiles(Path projectRoot) {
        Set<Path> changedFiles = new LinkedHashSet<>();

        for (String fileName : fileNames) {
            Path file = Path.of(fileName);

            // Resolve relative paths against the project root.
            if (!file.isAbsolute()) {
                file = projectRoot.resolve(file);
            }

            changedFiles.add(file.toAbsolutePath().normalize());
        }

        // Keep the command-line order while removing duplicate paths.
        return List.copyOf(changedFiles);
    }
}
