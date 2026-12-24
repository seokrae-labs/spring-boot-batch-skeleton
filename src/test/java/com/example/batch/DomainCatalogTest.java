package com.example.batch;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class DomainCatalogTest {

    private static final String ROOT = BatchApplication.class.getPackageName();
    private static final Pattern DOMAIN_PACKAGE = Pattern.compile(Pattern.quote(ROOT) + "\\.(\\w+)\\.domain(\\..+)?");
    private static final Path DOCS = Path.of("docs");
    private static final String MODEL_HEADING = "## 모델";
    private static final Pattern MODEL_ROW = Pattern.compile("\\| `(\\w+)` \\|.*");

    @Test
    void modelTableListsExactlyTheDomainTypes() throws IOException {
        Map<String, Set<String>> domains = domainTypes();
        Map<String, Set<String>> catalogs = catalogedTypes();
        List<String> problems = new ArrayList<>();

        domains.forEach((domain, types) -> types.stream()
                .filter(type -> !catalogs.getOrDefault(domain, Set.of()).contains(type))
                .forEach(type -> problems.add("docs/" + domain + ".md: the model table does not list " + type)));
        catalogs.forEach((domain, types) -> types.stream()
                .filter(type -> !domains.getOrDefault(domain, Set.of()).contains(type))
                .forEach(type -> problems.add("docs/" + domain + ".md: the model table lists " + type
                        + ", but " + domain + ".domain does not have it")));

        assertThat(problems).isEmpty();
    }

    private static Map<String, Set<String>> domainTypes() {
        Map<String, Set<String>> types = new TreeMap<>();
        for (JavaClass type : new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .importPackages(ROOT)) {
            Matcher matcher = DOMAIN_PACKAGE.matcher(type.getPackageName());
            if (matcher.matches() && type.isTopLevelClass()) {
                types.computeIfAbsent(matcher.group(1), domain -> new TreeSet<>()).add(type.getSimpleName());
            }
        }
        return types;
    }

    private static Map<String, Set<String>> catalogedTypes() throws IOException {
        Map<String, Set<String>> types = new TreeMap<>();
        try (var files = Files.newDirectoryStream(DOCS, "*.md")) {
            for (Path file : files) {
                String domain = file.getFileName().toString().replaceFirst("\\.md$", "");
                boolean inModel = false;
                for (String line : Files.readAllLines(file)) {
                    if (line.startsWith("## ")) {
                        inModel = line.equals(MODEL_HEADING);
                    }
                    Matcher matcher = MODEL_ROW.matcher(line);
                    if (inModel && matcher.matches()) {
                        types.computeIfAbsent(domain, name -> new TreeSet<>()).add(matcher.group(1));
                    }
                }
            }
        }
        return types;
    }
}
