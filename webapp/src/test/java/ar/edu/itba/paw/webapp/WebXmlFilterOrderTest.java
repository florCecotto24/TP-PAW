package ar.edu.itba.paw.webapp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/** {@code ApiHttpClient} builds the filter chain by hand; this pins that {@code web.xml} chains the same way. */
class WebXmlFilterOrderTest {

    private static final File WEB_XML = new File("src/main/webapp/WEB-INF/web.xml");

    private Document webXml;

    @BeforeEach
    void setUp() throws Exception {
        webXml = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(WEB_XML);
    }

    @Test
    void testLocaleFilterRunsBeforeOpenEntityManagerAndAfterSpringSecurityAndBeforeJersey() {
        // 1.Arrange — web.xml of the module

        // 2.Act
        final List<String> order = filterMappingNames();

        // 3.Assert
        final int security = order.indexOf("springSecurityFilterChain");
        assertTrue(order.indexOf("rydenEarlyLocaleFilter") < order.indexOf("openEntityManagerInViewFilter"));
        assertTrue(order.indexOf("openEntityManagerInViewFilter") < security);
        assertEquals(security + 1, order.indexOf("rydenLocaleFilter"));
        assertEquals(order.indexOf("rydenLocaleFilter") + 1, order.indexOf("jersey"));
    }

    @Test
    void testGzipFilterRunsFirst() {
        // 1.Arrange — web.xml of the module

        // 2.Act
        final List<String> order = filterMappingNames();

        // 3.Assert
        assertEquals("gzipFilter", order.get(0));
    }

    @Test
    void testEarlyLocaleFilterDelegatesToTheLocaleFilterBean() {
        // 1.Arrange — web.xml of the module

        // 2.Act
        final List<String> targets = initParamValues("rydenEarlyLocaleFilter", "targetBeanName");

        // 3.Assert
        assertEquals(List.of("rydenLocaleFilter"), targets);
    }

    private List<String> filterMappingNames() {
        final List<String> names = new ArrayList<>();
        final NodeList mappings = webXml.getElementsByTagName("filter-mapping");
        for (int i = 0; i < mappings.getLength(); i++) {
            names.add(((Element) mappings.item(i))
                    .getElementsByTagName("filter-name").item(0).getTextContent().trim());
        }
        return names;
    }

    private List<String> initParamValues(final String filterName, final String paramName) {
        final List<String> values = new ArrayList<>();
        final NodeList filters = webXml.getElementsByTagName("filter");
        for (int i = 0; i < filters.getLength(); i++) {
            final Element filter = (Element) filters.item(i);
            if (!filterName.equals(filter.getElementsByTagName("filter-name").item(0).getTextContent().trim())) {
                continue;
            }
            final NodeList params = filter.getElementsByTagName("init-param");
            for (int j = 0; j < params.getLength(); j++) {
                final Element param = (Element) params.item(j);
                if (paramName.equals(param.getElementsByTagName("param-name").item(0).getTextContent().trim())) {
                    values.add(param.getElementsByTagName("param-value").item(0).getTextContent().trim());
                }
            }
        }
        return values;
    }
}
