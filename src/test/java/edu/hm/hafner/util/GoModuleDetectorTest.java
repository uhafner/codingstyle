package edu.hm.hafner.util;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Tests the class {@link GoModuleDetector}. */
class GoModuleDetectorTest extends AbstractModuleDetectorTest {
    private static final String PATH_PREFIX_GO = "path/to/go/";
    private static final String EXPECTED_GO_MODULE = "example.com/hello/v2";

    @Override
    String getPathPrefix() {
        return PATH_PREFIX_GO;
    }

    @Override
    String getFileName() {
        return getPathPrefix() + "main.go";
    }

    @Override
    String getProjectFileName() {
        return GoModuleDetector.GO_MOD;
    }

    @ParameterizedTest(name = "[{index}] Module file: {0}")
    @ValueSource(
            strings = {
                "module example.com/hello/v2",
                "module example.com/hello/v2\r\n\r\ngo 1.25.0\r\n",
                "// module wrong\n\n  module\texample.com/hello/v2 // comment\n\nrequire module v1.0.0\n",
                "module example.com/hello/v2// comment",
                "module \"example.com/hello/v2\"",
                "module `example.com/hello/v2`",
                "module (\n\texample.com/hello/v2\n)\n",
                "go 1.25.0\nmodule(\n\"example.com/hello/v2\"\n)\n"
            })
    void shouldIdentifyModuleByReadingGoMod(final String content) {
        var detector = createDetector(content);

        assertThat(detector.guessModuleName(PREFIX + PATH_PREFIX_GO + "main.go"))
                .isEqualTo(EXPECTED_GO_MODULE);
        assertThat(detector.guessModuleName(PREFIX + PATH_PREFIX_GO + "in/between/main.go"))
                .isEqualTo(EXPECTED_GO_MODULE);
        assertThat(detector.guessModuleName(PREFIX + "path/to/main.go")).isEqualTo(StringUtils.EMPTY);
    }

    @ParameterizedTest(name = "[{index}] Module file: {0}")
    @ValueSource(strings = {"", "go 1.25.0", "module", "module // comment", "modules example.com", "// module wrong"})
    void shouldIgnoreFilesWithoutModuleDirective(final String content) {
        var detector = createDetector(content);

        assertThat(detector.guessModuleName(PREFIX + PATH_PREFIX_GO + "main.go"))
                .isEqualTo(StringUtils.EMPTY);
    }

    @Test
    void shouldUseInnermostModule() {
        var factory = createFileSystemStub(stub -> {
            when(stub.find(any(), anyString())).thenReturn(List.of("go.mod", "hack/ext/go.mod"));
            when(stub.open(PREFIX + "go.mod"))
                    .thenAnswer(fileName -> IOUtils.toInputStream("module hello.test", StandardCharsets.UTF_8));
            when(stub.open(PREFIX + "hack/ext/go.mod"))
                    .thenAnswer(fileName -> IOUtils.toInputStream("module ext", StandardCharsets.UTF_8));
        });

        var detector = new ModuleDetectorRunner(ROOT, factory);

        assertThat(detector.guessModuleName(PREFIX + "cpu/main.go")).isEqualTo("hello.test");
        assertThat(detector.guessModuleName(PREFIX + "hack/ext/sum.go")).isEqualTo("ext");
    }

    @Test
    void shouldFindModulesInFileSystem(@TempDir final Path workspace) throws IOException {
        createGoMod(workspace, "module hello.test");
        createGoMod(workspace.resolve("hack/ext"), "module ext");
        createGoMod(workspace.resolve("hack/extsub"), "module ext/sub");
        createGoMod(workspace.resolve("broken"), "go 1.25.0");

        assertThat(new GoModuleDetector().findModules(workspace))
                .containsExactly(entry("", "hello.test"), entry("hack/ext", "ext"), entry("hack/extsub", "ext/sub"));
    }

    @Test
    void shouldFindNoModulesInEmptyWorkspace(@TempDir final Path workspace) {
        assertThat(new GoModuleDetector().findModules(workspace)).isEmpty();
    }

    @Test
    void shouldNormalizeFoldersOfModules() {
        var fileSystem = createFileSystemStub(stub -> {
            when(stub.find(any(), anyString())).thenReturn(List.of("windows\\sub\\go.mod", PREFIX + "absolute/go.mod"));
            when(stub.open(PREFIX + "windows/sub/go.mod"))
                    .thenAnswer(fileName -> IOUtils.toInputStream("module win", StandardCharsets.UTF_8));
            when(stub.open(PREFIX + "absolute/go.mod"))
                    .thenAnswer(fileName -> IOUtils.toInputStream("module abs", StandardCharsets.UTF_8));
        });

        assertThat(new GoModuleDetector(fileSystem).findModules(ROOT))
                .containsExactly(entry("absolute", "abs"), entry("windows/sub", "win"));
    }

    private void createGoMod(final Path folder, final String content) throws IOException {
        Files.createDirectories(folder);
        Files.writeString(folder.resolve(GoModuleDetector.GO_MOD), content);
    }

    private ModuleDetectorRunner createDetector(final String content) {
        return new ModuleDetectorRunner(ROOT, createFileSystemStub(stub -> {
            when(stub.find(any(), anyString())).thenReturn(List.of(PATH_PREFIX_GO + GoModuleDetector.GO_MOD));
            when(stub.open(anyString())).thenAnswer(fileName -> IOUtils.toInputStream(content, StandardCharsets.UTF_8));
        }));
    }
}
