package edu.hm.hafner.util;

import edu.hm.hafner.util.ModuleDetectorRunner.DefaultFileSystemFacade;
import edu.hm.hafner.util.ModuleDetectorRunner.FileSystemFacade;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

/**
 * Detects module names by parsing Go module files.
 *
 * @author Ullrich Hafner
 * @see <a href="https://go.dev/ref/mod#go-mod-file">Go module file reference</a>
 */
public class GoModuleDetector extends AbstractModuleDetector {
    static final String GO_MOD = "go.mod";

    /**
     * Detects the module directive, i.e., {@code module example.com/name}. The module path might be quoted or enclosed
     * in a parenthesized block. Go module files do not support block comments.
     */
    private static final Pattern MODULE_DIRECTIVE =
            Pattern.compile("^\\h*module(?:\\h+|\\h*\\(\\s*)[\"`]?(?<name>[^\\s\"`()]+)", Pattern.MULTILINE);

    private static final String LINE_COMMENT = "//";
    private static final String BACK_SLASH = "\\";

    /** Creates a new instance of {@link GoModuleDetector} that reads the module files from the file system. */
    public GoModuleDetector() {
        this(new DefaultFileSystemFacade());
    }

    GoModuleDetector(final FileSystemFacade fileSystemFacade) {
        super(fileSystemFacade);
    }

    /**
     * Finds all Go modules in the specified workspace. Files without a module directive are skipped.
     *
     * @param workspace the workspace to scan for Go module files
     * @return the module names, mapped by the folder of the module. The folders are relative to the workspace and use
     *     {@code /} as separator, the workspace itself is represented by an empty string.
     */
    public Map<String, String> findModules(final Path workspace) {
        var root = new PathUtil().getAbsolutePath(workspace) + SLASH;

        Map<String, String> modules = new TreeMap<>();
        for (String fileName : getFactory().find(workspace, getPattern())) {
            var relativePath = Strings.CS.removeStart(fileName.replace(BACK_SLASH, SLASH), root);
            var name = parseGoMod(root + relativePath);
            if (!name.isEmpty()) {
                modules.put(Strings.CS.removeEnd(Strings.CS.removeEnd(relativePath, GO_MOD), SLASH), name);
            }
        }
        return modules;
    }

    @Override
    String getPattern() {
        return ALL_DIRECTORIES + GO_MOD;
    }

    @Override
    void collectProjects(final Map<String, String> mapping, final List<String> projects) {
        for (String fileName : projects) {
            if (fileName.endsWith(GO_MOD)) {
                addMapping(mapping, fileName, GO_MOD, parseGoMod(fileName));
            }
        }
    }

    /**
     * Returns the module path stored in the Go module file.
     *
     * @param goMod file name of the Go module file
     * @return the module path or an empty string if the module path could not be resolved
     */
    private String parseGoMod(final String goMod) {
        try (var file = getFactory().open(goMod)) {
            var matcher = MODULE_DIRECTIVE.matcher(IOUtils.toString(file, StandardCharsets.UTF_8));
            if (matcher.find()) {
                return StringUtils.substringBefore(matcher.group("name"), LINE_COMMENT);
            }
        } catch (IOException | InvalidPathException ignored) {
            // ignore
        }
        return StringUtils.EMPTY;
    }
}
