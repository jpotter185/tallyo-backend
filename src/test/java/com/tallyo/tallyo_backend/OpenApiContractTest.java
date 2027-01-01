package com.tallyo.tallyo_backend;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.tallyo.tallyo_backend.dto.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.yaml.snakeyaml.Yaml;

import java.io.Reader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The frontend's types are generated from openapi.yaml, which is written by hand. These fail when
 * a field, endpoint or param is in the code but not in there, or the other way round.
 */
class OpenApiContractTest {

    // Each response class and its schema. A new one has to be added here.
    private static final Map<Class<?>, String> SCHEMAS = Map.ofEntries(
            Map.entry(ApiError.class, "ApiError"),
            Map.entry(CurrentContext.class, "CurrentContext"),
            Map.entry(GameDetailsResponse.class, "GameDetails"),
            Map.entry(GameOddResponse.class, "GameOdd"),
            Map.entry(GameResponse.class, "Game"),
            Map.entry(InjuredPlayerResponse.class, "InjuredPlayer"),
            Map.entry(InjuryReportResponse.class, "InjuryReport"),
            Map.entry(LeagueMetadataResponse.class, "LeagueMetadata"),
            Map.entry(LiveOddsResponse.class, "LiveOdds"),
            Map.entry(PageResponse.class, "GamesPage"),
            Map.entry(PlayByPlayResponse.class, "PlayByPlay"),
            Map.entry(PlayGroupResponse.class, "PlayGroup"),
            Map.entry(PlayPeriodResponse.class, "PlayPeriod"),
            Map.entry(PlayResponse.class, "Play"),
            Map.entry(PlayerStatGroupResponse.class, "PlayerStatGroup"),
            Map.entry(PlayerStatLineResponse.class, "PlayerStatLine"),
            Map.entry(QbDepthChartEntryResponse.class, "QbDepthChartEntry"),
            Map.entry(ScoringPlayResponse.class, "ScoringPlay"),
            Map.entry(StandingsGroupResponse.class, "StandingsGroup"),
            Map.entry(StandingsTeamResponse.class, "StandingsTeam"),
            Map.entry(StatLeaderResponse.class, "StatLeader"),
            Map.entry(StatResponse.class, "TeamStats"),
            Map.entry(TeamInjuryReportResponse.class, "TeamInjuryReport"),
            Map.entry(TeamKeyResponse.class, "TeamKey"),
            Map.entry(TeamResponse.class, "Team"),
            Map.entry(UpdateResponse.class, "UpdateResponse"),
            Map.entry(WhoamiResponse.class, "WhoamiResponse"));

    // Answered by Spring rather than by a class in dto.
    private static final Set<String> OTHER_SCHEMAS = Set.of("HealthResponse", "ProtectedResourceMetadata");
    private static final Set<String> OTHER_PATHS =
            Set.of("/mcp", "/actuator/health", "/.well-known/oauth-protected-resource");

    private final Map<String, Object> spec = readSpec();

    @Test
    void everySchemaHasTheFieldsOfItsClass() {
        Map<String, Object> schemas = map(map(spec.get("components")).get("schemas"));
        assertThat(schemas.keySet()).containsExactlyInAnyOrderElementsOf(
                union(SCHEMAS.values(), OTHER_SCHEMAS));

        SCHEMAS.forEach((type, name) -> assertThat(map(map(schemas.get(name)).get("properties")).keySet())
                .as("%s in openapi.yaml and %s", name, type.getSimpleName())
                .containsExactlyInAnyOrderElementsOf(jsonFields(type)));
    }

    @Test
    void everyEndpointIsListedWithItsParams() throws Exception {
        Map<String, Set<String>> inSpec = new TreeMap<>();
        map(spec.get("paths")).forEach((path, operations) -> {
            if (!OTHER_PATHS.contains(path)) {
                map(operations).forEach((method, operation) ->
                        inSpec.put(method.toUpperCase() + " " + path, queryParams(map(operation))));
            }
        });

        assertThat(endpointsInCode()).isEqualTo(inSpec);
    }

    private static Map<String, Set<String>> endpointsInCode() throws ClassNotFoundException {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        Map<String, Set<String>> endpoints = new TreeMap<>();
        for (var bean : scanner.findCandidateComponents(OpenApiContractTest.class.getPackageName())) {
            Class<?> controller = Class.forName(((AnnotatedBeanDefinition) bean).getMetadata().getClassName());
            String base = path(AnnotatedElementUtils.findMergedAnnotation(controller, RequestMapping.class));
            for (Method method : controller.getDeclaredMethods()) {
                RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
                if (mapping != null) {
                    endpoints.put(mapping.method()[0] + " " + base + path(mapping), queryParams(method));
                }
            }
        }
        return endpoints;
    }

    private static String path(RequestMapping mapping) {
        return mapping == null || mapping.path().length == 0 ? "" : mapping.path()[0];
    }

    private static Set<String> queryParams(Method method) {
        return Arrays.stream(method.getParameters())
                .filter(parameter -> parameter.isAnnotationPresent(RequestParam.class))
                .map(Parameter::getName)
                .collect(Collectors.toCollection(TreeSet::new));
    }

    @SuppressWarnings("unchecked")
    private static Set<String> queryParams(Map<String, Object> operation) {
        return ((List<Object>) operation.getOrDefault("parameters", List.of())).stream()
                .map(OpenApiContractTest::map)
                .filter(parameter -> "query".equals(parameter.get("in")))
                .map(parameter -> (String) parameter.get("name"))
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private static List<String> jsonFields(Class<?> type) {
        return Arrays.stream(type.getDeclaredFields())
                .filter(field -> !Modifier.isStatic(field.getModifiers()))
                .map(OpenApiContractTest::jsonName)
                .toList();
    }

    private static String jsonName(Field field) {
        JsonProperty property = field.getAnnotation(JsonProperty.class);
        return property != null ? property.value() : field.getName();
    }

    private static Set<String> union(Iterable<String> first, Iterable<String> second) {
        Set<String> all = new TreeSet<>();
        first.forEach(all::add);
        second.forEach(all::add);
        return all;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        return (Map<String, Object>) value;
    }

    private static Map<String, Object> readSpec() {
        try (Reader reader = Files.newBufferedReader(Path.of("openapi.yaml"))) {
            return new Yaml().load(reader);
        } catch (Exception e) {
            throw new IllegalStateException("Could not read openapi.yaml", e);
        }
    }
}
