package edu.hm.hafner.util;

import edu.hm.hafner.util.ModuleDetectorRunner.FileSystemFacade;
import java.util.List;
import java.util.Map;
import org.apache.commons.lang3.StringUtils;

/** Detects module names by parsing the name of a source file, the ANT build.xml. */
class AntModuleDetector extends AbstractModuleDetector {
    static final String ANT_PROJECT = "build.xml";

    AntModuleDetector(final FileSystemFacade fileSystemFacade) {
        super(fileSystemFacade);
    }

    @Override
    String getPattern() {
        return ALL_DIRECTORIES + ANT_PROJECT;
    }

    @Override
    void collectProjects(final Map<String, String> mapping, final List<String> projects) {
        for (String fileName : projects) {
            if (fileName.endsWith(ANT_PROJECT)) {
                addMapping(mapping, fileName, ANT_PROJECT, parseBuildXml(fileName));
            }
        }
    }

    /**
     * Returns the project name stored in the Ant build.xml.
     *
     * @param buildXml Ant build.xml file name
     * @return the project name or an empty string if the name could not be resolved
     */
    private String parseBuildXml(final String buildXml) {
        return readRootElement(buildXml)
                .filter(project -> "project".equals(project.getNodeName()))
                .map(project -> StringUtils.trimToEmpty(project.getAttribute("name")))
                .orElse(StringUtils.EMPTY);
    }
}
