package edu.hm.hafner.util;

import edu.hm.hafner.util.ModuleDetectorRunner.FileSystemFacade;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.apache.commons.lang3.StringUtils;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;

/** Abstract class for all Module Detectors. */
abstract class AbstractModuleDetector {
    static final String SLASH = "/";
    static final String ALL_DIRECTORIES = "**/";
    static final String PLUS = ", ";

    private final FileSystemFacade factory;

    /**
     * Collects all projects of a specific type.
     *
     * @param mapping the mapping of path prefixes to module names
     * @param projects the projects of a specific type
     */
    abstract void collectProjects(Map<String, String> mapping, List<String> projects);

    /**
     * Returns the names of all project files in the following structure: {@code **\/build.xml}.
     *
     * @return pattern
     */
    abstract String getPattern();

    AbstractModuleDetector(final FileSystemFacade fileSystemFacade) {
        factory = fileSystemFacade;
    }

    void addMapping(
            final Map<String, String> mapping, final String fileName, final String suffix, final String moduleName) {
        if (StringUtils.isNotBlank(moduleName)) {
            mapping.put(StringUtils.substringBeforeLast(fileName, suffix), moduleName);
        }
    }

    FileSystemFacade getFactory() {
        return factory;
    }

    /**
     * Reads the root element of the specified XML file. External entities are not resolved.
     *
     * @param fileName the name of the XML file
     * @return the root element, or {@link Optional#empty()} if the file could not be read or parsed
     */
    @SuppressFBWarnings(value = "XXE_DOCUMENT", justification = "The parser is secured by SecureXmlParserFactory")
    Optional<Element> readRootElement(final String fileName) {
        try (var file = factory.open(fileName)) {
            return Optional.of(new SecureXmlParserFactory()
                    .createDocumentBuilder()
                    .parse(file)
                    .getDocumentElement());
        } catch (IOException | SAXException | IllegalArgumentException ignored) { // also InvalidPathException
            return Optional.empty();
        }
    }
}
