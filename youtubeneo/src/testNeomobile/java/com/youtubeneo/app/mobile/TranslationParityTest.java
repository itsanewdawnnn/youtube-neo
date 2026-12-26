package com.youtubeneo.app.mobile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilderFactory;

/**
 * E-25: guards Indonesian string completeness and placeholder parity for the phone module and the
 * shared common module. Locales other than Indonesian intentionally fall back to English for the
 * phone-only strings.
 */
public class TranslationParityTest {
    private static final Pattern PLACEHOLDER =
            Pattern.compile("%(?:\\d+\\$)?[-#+ 0,(]*\\d*(?:\\.\\d+)?[sdfxXcbeEgGaA]|%");

    private static File resource(String path) {
        File f = new File(path);
        if (!f.exists()) f = new File("../" + path);
        if (!f.exists()) f = new File("youtubeneo/" + path);
        return f;
    }

    private static class Strings {
        final Map<String, String> values = new HashMap<>();
        final Set<String> untranslatable = new HashSet<>();
        final Map<String, Set<String>> plurals = new HashMap<>();
    }

    private static Strings parse(File file) throws Exception {
        Document doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file);
        Strings out = new Strings();
        NodeList nodes = doc.getDocumentElement().getChildNodes();
        for (int i = 0; i < nodes.getLength(); i++) {
            if (!(nodes.item(i) instanceof Element)) continue;
            Element el = (Element) nodes.item(i);
            String name = el.getAttribute("name");
            if ("string".equals(el.getTagName())) {
                out.values.put(name, el.getTextContent());
                if ("false".equals(el.getAttribute("translatable"))) {
                    out.untranslatable.add(name);
                }
            } else if ("plurals".equals(el.getTagName())) {
                Set<String> quantities = new HashSet<>();
                NodeList items = el.getChildNodes();
                for (int j = 0; j < items.getLength(); j++) {
                    if (items.item(j) instanceof Element) {
                        quantities.add(((Element) items.item(j)).getAttribute("quantity"));
                    }
                }
                out.plurals.put(name, quantities);
            }
        }
        return out;
    }

    private static List<String> placeholders(String value) {
        List<String> found = new ArrayList<>();
        Matcher m = PLACEHOLDER.matcher(value);
        while (m.find()) found.add(m.group());
        Collections.sort(found);
        return found;
    }

    private static void assertComplete(String modulePath) throws Exception {
        Strings base = parse(resource(modulePath + "/src/" + (modulePath.equals("common") ? "main" : "neomobile") + "/res/values/strings.xml"));
        Strings tr = parse(resource(modulePath + "/src/" + (modulePath.equals("common") ? "main" : "neomobile") + "/res/values-in/strings.xml"));

        Set<String> missing = new TreeSet<>(base.values.keySet());
        // translatable="false" values (app name, URLs, build endpoints) are not copied into locale files.
        missing.removeAll(base.untranslatable);
        missing.removeAll(tr.values.keySet());
        assertEquals(modulePath + " missing Indonesian strings", Collections.emptySet(), missing);

        List<String> placeholderMismatch = new ArrayList<>();
        for (Map.Entry<String, String> e : base.values.entrySet()) {
            if (base.untranslatable.contains(e.getKey())) continue;
            String translated = tr.values.get(e.getKey());
            if (translated != null && !placeholders(e.getValue()).equals(placeholders(translated))) {
                placeholderMismatch.add(e.getKey());
            }
        }
        assertEquals(modulePath + " placeholder mismatch", Collections.emptyList(), placeholderMismatch);

        Set<String> missingPlurals = new TreeSet<>(base.plurals.keySet());
        missingPlurals.removeAll(tr.plurals.keySet());
        assertEquals(modulePath + " missing Indonesian plurals", Collections.emptySet(), missingPlurals);
        for (String name : tr.plurals.keySet()) {
            assertTrue(modulePath + " plural " + name + " must define other",
                    tr.plurals.get(name).contains("other"));
        }
    }

    @Test
    public void phoneStringsIndonesianComplete() throws Exception {
        assertComplete("youtubeneo");
    }

    @Test
    public void commonStringsIndonesianComplete() throws Exception {
        assertComplete("common");
    }
}
