package dev.changetrail.bench;

import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

record SurefireReports(Set<String> testClasses, Set<String> failingClasses, int reportCount) {

    SurefireReports {
        testClasses = Set.copyOf(testClasses);
        failingClasses = Set.copyOf(failingClasses);
    }

    static SurefireReports read(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) {
            return new SurefireReports(Set.of(), Set.of(), 0);
        }

        List<Path> reports;
        try (var paths = Files.list(directory)) {
            reports = paths.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().startsWith("TEST-"))
                    .filter(path -> path.getFileName().toString().endsWith(".xml"))
                    .sorted()
                    .toList();
        }

        Set<String> classes = new HashSet<>();
        Set<String> failures = new HashSet<>();
        DocumentBuilder parser = createParser();

        for (Path report : reports) {
            try {
                var document = parser.parse(report.toFile());
                NodeList suites = document.getElementsByTagName("testsuite");

                if (suites.getLength() == 0) {
                    throw new IOException("No testsuite in Surefire report: " + report);
                }

                for (int i = 0; i < suites.getLength(); i++) {
                    readSuite((Element) suites.item(i), classes, failures);
                }
            } catch (SAXException | NumberFormatException e) {
                throw new IOException("Invalid Surefire XML: " + report, e);
            }
        }

        return new SurefireReports(classes, failures, reports.size());
    }

    private static void readSuite(Element suite, Set<String> classes, Set<String> failures) {
        String suiteName = suite.getAttribute("name");
        boolean hasCases = false;
        boolean hasFailure = false;

        // Direct children avoid counting a nested suite twice.
        for (var child = suite.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (!(child instanceof Element test) || !test.getTagName().equals("testcase")) {
                continue;
            }

            hasCases = true;
            String name = test.getAttribute("classname");
            if (name.isBlank()) {
                name = suiteName;
            }
            if (!name.isBlank()) {
                classes.add(name);
                if (hasChild(test, "failure") || hasChild(test, "error")) {
                    failures.add(name);
                    hasFailure = true;
                }
            }
        }

        // Some providers report a setup failure only in the suite totals.
        if (!suiteName.isBlank()) {
            if (!hasCases && positive(suite, "tests")) {
                classes.add(suiteName);
            }
            if (!hasFailure && (positive(suite, "failures") || positive(suite, "errors"))) {
                classes.add(suiteName);
                failures.add(suiteName);
            }
        }
    }

    private static boolean hasChild(Element element, String name) {
        for (var child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element tag && tag.getTagName().equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static boolean positive(Element element, String attribute) {
        String value = element.getAttribute(attribute);
        return !value.isBlank() && Integer.parseInt(value) > 0;
    }

    private static DocumentBuilder createParser() throws IOException {
        try {
            // Reports are supplied by the target project, so never resolve external XML entities.
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            DocumentBuilder parser = factory.newDocumentBuilder();
            parser.setErrorHandler(new DefaultHandler() {
                /**
                 * Rejects a malformed test report instead of counting incomplete results.
                 *
                 * @param error the XML parsing failure
                 * @throws SAXException the reported parsing failure
                 */
                @Override
                public void error(SAXParseException error) throws SAXException {
                    throw error;
                }

                /**
                 * Rejects a malformed test report instead of counting incomplete results.
                 *
                 * @param error the XML parsing failure
                 * @throws SAXException the reported parsing failure
                 */
                @Override
                public void fatalError(SAXParseException error) throws SAXException {
                    throw error;
                }
            });
            return parser;
        } catch (ParserConfigurationException e) {
            throw new IOException("Cannot configure secure XML parser", e);
        }
    }
}
