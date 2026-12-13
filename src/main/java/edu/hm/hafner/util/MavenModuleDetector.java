package edu.hm.hafner.util;

import edu.hm.hafner.util.ModuleDetectorRunner.FileSystemFacade;
import java.util.List;
import java.util.Map;
import org.apache.commons.lang3.StringUtils;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/** Detects module names by parsing the name of a source file, the Maven pom.xml. */
class MavenModuleDetector extends AbstractModuleDetector {
    static final String MAVEN_POM = "pom.xml";
    private static final String PROJECT = "project";

    MavenModuleDetector(final FileSystemFacade fileSystemFacade) {
        super(fileSystemFacade);
    }

    @Override
    String getPattern() {
        return ALL_DIRECTORIES + MAVEN_POM;
    }

    @Override
    void collectProjects(final Map<String, String> mapping, final List<String> projects) {
        for (String fileName : projects) {
            if (fileName.endsWith(MAVEN_POM)) {
                addMapping(mapping, fileName, MAVEN_POM, parsePom(fileName));
            }
        }
    }

    /**
     * Returns the project name stored in the POM.
     *
     * @param pom Maven POM file name
     * @return the project name or an empty string if the name could not be resolved
     */
    private String parsePom(final String pom) {
        var name = parsePomAttribute(pom, "name");

        return StringUtils.defaultIfBlank(name, parsePomAttribute(pom, "artifactId"));
    }

    private String parsePomAttribute(final String pom, final String tagName) {
        return readRootElement(pom)
                .filter(project -> PROJECT.equals(project.getNodeName()))
                .map(project -> getChildText(project, tagName))
                .orElse(StringUtils.EMPTY);
    }

    private String getChildText(final Element parent, final String tagName) {
        var children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            var child = children.item(i);
            if (child.getNodeType() == Node.ELEMENT_NODE && tagName.equals(child.getNodeName())) {
                return StringUtils.trimToEmpty(child.getTextContent());
            }
        }
        return StringUtils.EMPTY;
    }
}
