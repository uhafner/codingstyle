package edu.hm.hafner.util;

import com.google.errorprone.annotations.MustBeClosed;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileSystems;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.commons.lang3.StringUtils;

/**
 * Detects module names by parsing the name of a source file, the Maven pom.xml file, the ANT build.xml file, or the Go
 * go.mod file.
 *
 * @author Ullrich Hafner
 * @author Christoph Laeubrich (support for OSGi-Bundles)
 */
public class ModuleDetectorRunner {
    private static final String BACK_SLASH = "\\";
    private static final String SLASH = "/";
    private static final String ALL_DIRECTORIES = "**/";

    /** A list of all module detectors (e.g., Maven). */
    private final List<AbstractModuleDetector> moduleDetectors;
    /** The factory to create input streams with. */
    private final FileSystemFacade fileSystemFacade;
    /** Maps file names to module names. */
    private final Map<String, String> fileNameToModuleName;
    /** Sorted list of file name prefixes. */
    private final List<String> prefixes;

    /**
     * Creates a new instance of {@link ModuleDetectorRunner} that scans the file system for module files.
     *
     * @param workspace the workspace to scan for module files
     */
    public ModuleDetectorRunner(final Path workspace) {
        this(workspace, new DefaultFileSystemFacade());
    }

    /**
     * Creates a new instance of {@link ModuleDetectorRunner}.
     *
     * @param workspace the workspace to scan for module files
     * @param fileSystemFacade file system facade to find and load the files with
     */
    public ModuleDetectorRunner(final Path workspace, final FileSystemFacade fileSystemFacade) {
        this.fileSystemFacade = fileSystemFacade;

        moduleDetectors = Arrays.asList(
                new AntModuleDetector(this.fileSystemFacade),
                new GoModuleDetector(this.fileSystemFacade),
                new GradleModuleDetector(this.fileSystemFacade),
                new MavenModuleDetector(this.fileSystemFacade),
                new OsgiModuleDetector(this.fileSystemFacade));

        fileNameToModuleName = createFilesToModuleMapping(workspace);
        prefixes = new ArrayList<>(fileNameToModuleName.keySet());
        Collections.sort(prefixes);
    }

    /**
     * Returns a mapping of path prefixes to module names.
     *
     * @param workspace the workspace to start scanning for files
     * @return the mapping of path prefixes to module names
     */
    private Map<String, String> createFilesToModuleMapping(final Path workspace) {
        Map<String, String> mapping = new HashMap<>();

        List<String> projects = find(workspace);

        for (AbstractModuleDetector moduleDetector : moduleDetectors) {
            moduleDetector.collectProjects(mapping, projects);
        }

        return mapping;
    }

    /**
     * Uses the path prefixes of pom.xml or build.xml files to guess a module name for the specified file.
     *
     * @param originalFileName file name to guess a module for, must be an absolute path
     * @return a module name or an empty string
     */
    public String guessModuleName(final String originalFileName) {
        var fullPath = originalFileName.replace('\\', '/');

        var guessedModule = StringUtils.EMPTY;
        for (String path : prefixes) {
            if (fullPath.startsWith(path) && fileNameToModuleName.containsKey(path)) {
                guessedModule = fileNameToModuleName.get(path);
            }
        }
        return guessedModule;
    }

    /**
     * Finds files of the matching pattern.
     *
     * @param path root path to scan in
     * @return the found files (as absolute paths)
     */
    private List<String> find(final Path path) {
        List<String> absoluteFileNames = new ArrayList<>();

        for (AbstractModuleDetector moduleDetector : moduleDetectors) {
            var relativeFileNames = fileSystemFacade.find(path, moduleDetector.getPattern());
            for (String relativeFileName : relativeFileNames) {
                var relativePath = normalizePath(relativeFileName);
                if (relativePath.startsWith(SLASH)) {
                    absoluteFileNames.add(relativePath);
                } else {
                    absoluteFileNames.add(new PathUtil().getAbsolutePath(path) + SLASH + relativePath);
                }
            }
        }

        return absoluteFileNames;
    }

    private String normalizePath(final String fileName) {
        return fileName.replace(BACK_SLASH, SLASH);
    }

    /** Facade for file system operations. May be replaced by stubs in test cases. */
    public interface FileSystemFacade {
        /**
         * Returns all file names that match the specified pattern.
         *
         * @param root root directory to start the search from
         * @param pattern the Ant pattern to search for
         * @return the found file names
         */
        List<String> find(Path root, String pattern);

        /**
         * Creates an {@link InputStream} from the specified filename.
         *
         * @param fileName the file name
         * @return the input stream
         * @throws IOException if the stream could not be opened
         * @throws InvalidPathException if the file name is invalid
         */
        @MustBeClosed
        InputStream open(String fileName) throws IOException, InvalidPathException;
    }

    /**
     * Provides file system operations using the real file system. The patterns are comma separated lists of glob
     * patterns, where a leading {@code **}{@code /} also matches files in the root folder. The folders of version
     * control systems are skipped.
     */
    static class DefaultFileSystemFacade implements FileSystemFacade {
        private static final Set<String> SKIPPED_FOLDERS = Set.of(".git", ".svn", ".hg", "node_modules");

        @Override
        public List<String> find(final Path root, final String pattern) {
            var matchers = createMatchers(pattern);
            var visitor = new MatchingFileVisitor(root, matchers);
            try {
                Files.walkFileTree(root, visitor);
            } catch (IOException ignored) {
                // return the files found so far
            }
            return visitor.getMatches();
        }

        private List<PathMatcher> createMatchers(final String pattern) {
            var fileSystem = FileSystems.getDefault();
            List<PathMatcher> matchers = new ArrayList<>();
            for (String glob : StringUtils.split(pattern, ',')) {
                var trimmed = glob.trim();
                if (!trimmed.isEmpty()) {
                    matchers.add(fileSystem.getPathMatcher("glob:" + trimmed));
                    if (trimmed.startsWith(ALL_DIRECTORIES)) {
                        matchers.add(fileSystem.getPathMatcher("glob:" + trimmed.substring(ALL_DIRECTORIES.length())));
                    }
                }
            }
            return matchers;
        }

        @MustBeClosed
        @Override
        public InputStream open(final String fileName) throws IOException, InvalidPathException {
            return Files.newInputStream(Path.of(fileName));
        }

        private static class MatchingFileVisitor extends SimpleFileVisitor<Path> {
            private final Path root;
            private final List<PathMatcher> matchers;
            private final List<String> matches = new ArrayList<>();

            MatchingFileVisitor(final Path root, final List<PathMatcher> matchers) {
                super();

                this.root = root;
                this.matchers = matchers;
            }

            List<String> getMatches() {
                return matches;
            }

            @Override
            public FileVisitResult preVisitDirectory(final Path dir, final BasicFileAttributes attrs) {
                var name = dir.getFileName();
                if (name != null && !dir.equals(root) && SKIPPED_FOLDERS.contains(name.toString())) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(final Path file, final BasicFileAttributes attrs) {
                var relative = root.relativize(file);
                if (matchers.stream().anyMatch(matcher -> matcher.matches(relative))) {
                    matches.add(relative.toString().replace(BACK_SLASH, SLASH));
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(final Path file, final IOException exc) {
                return FileVisitResult.CONTINUE;
            }
        }
    }
}
