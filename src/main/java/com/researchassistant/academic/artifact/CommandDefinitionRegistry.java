package com.researchassistant.academic.artifact;

import java.util.*;
import org.springframework.stereotype.Service;

/** Single definition used by capabilities, parser and the application artifact router. */
@Service
public class CommandDefinitionRegistry {
    public record CommandDefinition(String command, List<String> aliases, String label, String description,
            String artifactType, String executionType, String argumentPolicy, int displayOrder,
            boolean primaryVisible, boolean available, boolean executionSupported) {}
    public static final Set<String> EXECUTION_TYPES = Set.of("IMAGE", "TABLE", "CHART", "DIAGRAM", "FLOWCHART", "CITATION");
    public static final List<CommandDefinition> ALL_COMMANDS = List.of(
        definition("image", List.of("/img", "/picture"), "Image", "Illustrate supplied project concepts", "IMAGE", "IMAGE", "PROJECT_CONTEXT", 1, true),
        definition("table", List.of("/grid"), "Table", "Organise project facts or reviewed evidence", "TABLE", "TABLE", "PROJECT_CONTEXT", 2, true),
        definition("chart", List.of("/graph", "/plot"), "Chart", "Plot supplied values or a named project dataset", "CHART", "CHART", "NUMERIC_DATA_OR_DATASET", 3, true),
        definition("diagram", List.of("/architecture"), "Diagram", "Render a conceptual project diagram", "DIAGRAM", "DIAGRAM", "PROJECT_CONTEXT", 4, true),
        definition("flowchart", List.of("/process", "/workflow"), "Flowchart", "Render supplied activities in sequence", "FLOWCHART", "FLOWCHART", "PROJECT_CONTEXT", 5, true),
        definition("cite", List.of("/citation", "/reference"), "Citation", "Ground section claims in selected project sources", "CITATION", "CITATION", "PROJECT_SOURCES", 6, true),
        definition("figure", List.of("/fig"), "Figure", "Create a captioned conceptual project figure", "FIGURE", "DIAGRAM", "PROJECT_CONTEXT", 7, false),
        definition("matrix", List.of("/comparison"), "Matrix", "Tabulate project details or reviewed evidence", "MATRIX", "TABLE", "PROJECT_CONTEXT", 8, false)
    );
    private static CommandDefinition definition(String name, List<String> aliases, String label, String description,
            String artifact, String executor, String arguments, int order, boolean primary) {
        return new CommandDefinition("/"+name, aliases, label, description, artifact, executor, arguments, order, primary, true, EXECUTION_TYPES.contains(executor));
    }
    public List<CommandDefinition> getAll() { return ALL_COMMANDS; }
    public static Optional<CommandDefinition> find(String input) {
        String name = input.trim().toLowerCase(Locale.ROOT);
        if (!name.startsWith("/")) name = "/"+name;
        String key = name;
        return ALL_COMMANDS.stream().filter(c -> c.command().equals(key) || c.aliases().contains(key)).findFirst();
    }
    public List<CommandDefinition> search(String input) {
        String query = Objects.toString(input, "").trim().toLowerCase(Locale.ROOT).replace("/", "");
        return ALL_COMMANDS.stream().filter(c -> (c.command()+" "+c.label()+" "+c.description()+" "+c.aliases()).toLowerCase(Locale.ROOT).contains(query)).toList();
    }
}
