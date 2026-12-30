package org.sopt.aepisode.openapi;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.yaml.snakeyaml.Yaml;

@SpringBootTest
@ActiveProfiles("test")
class OpenApiContractTest {

	private static final String ROOT = "openapi.yaml";

	@Autowired
	@Qualifier("requestMappingHandlerMapping")
	RequestMappingHandlerMapping handlerMapping;

	@Test
	void 구현한_API는_모두_명세에_있다() throws Exception {
		Set<String> implemented = new TreeSet<>();
		handlerMapping.getHandlerMethods().keySet().forEach(info ->
			info.getPatternValues().stream()
				.filter(path -> path.startsWith("/api/"))
				.forEach(path -> info.getMethodsCondition().getMethods()
					.forEach(method -> implemented.add(method + " " + path))));

		assertThat(readSpec()).containsAll(implemented);
	}

	@Test
	void 명세의_참조는_모두_실제로_있다() throws Exception {
		Set<String> visitedFiles = new TreeSet<>();
		Set<String> brokenRefs = new TreeSet<>();

		checkRefs(ROOT, visitedFiles, brokenRefs);

		assertThat(visitedFiles).contains(ROOT, "common.yaml");
		assertThat(brokenRefs).isEmpty();
	}

	private Set<String> readSpec() throws Exception {
		Set<String> spec = new TreeSet<>();
		Map<?, ?> paths = (Map<?, ?>) load(ROOT).get("paths");
		for (var path : paths.entrySet()) {
			String ref = (String) ((Map<?, ?>) path.getValue()).get("$ref");
			Map<?, ?> operations = (Map<?, ?>) resolve(ROOT, ref);
			operations.keySet().forEach(method -> spec.add(method.toString().toUpperCase() + " " + path.getKey()));
		}
		return spec;
	}

	private void checkRefs(String file, Set<String> visitedFiles, Set<String> brokenRefs) throws Exception {
		if (visitedFiles.add(file)) {
			checkRefs(file, load(file), visitedFiles, brokenRefs);
		}
	}

	private void checkRefs(String file, Object node, Set<String> visitedFiles, Set<String> brokenRefs) throws Exception {
		if (node instanceof List<?> list) {
			for (Object item : list) {
				checkRefs(file, item, visitedFiles, brokenRefs);
			}
		}
		if (node instanceof Map<?, ?> map) {
			if (map.get("$ref") instanceof String ref) {
				String target = targetFile(file, ref);
				if (!resource(target).exists() || resolve(file, ref) == null) {
					brokenRefs.add(file + " -> " + ref);
					return;
				}
				checkRefs(target, visitedFiles, brokenRefs);
			}
			for (Object value : map.values()) {
				checkRefs(file, value, visitedFiles, brokenRefs);
			}
		}
	}

	private Object resolve(String file, String ref) throws Exception {
		Object node = load(targetFile(file, ref));
		for (String key : ref.substring(ref.indexOf("#/") + 2).split("/")) {
			node = node instanceof Map<?, ?> map ? map.get(key) : null;
		}
		return node;
	}

	private String targetFile(String file, String ref) {
		String path = ref.substring(0, ref.indexOf('#'));
		return path.isEmpty() ? file : URI.create(file).resolve(path).toString();
	}

	private Map<String, Object> load(String file) throws Exception {
		try (InputStream input = resource(file).getInputStream()) {
			return new Yaml().load(input);
		}
	}

	private ClassPathResource resource(String file) {
		return new ClassPathResource("openapi/" + file);
	}
}
