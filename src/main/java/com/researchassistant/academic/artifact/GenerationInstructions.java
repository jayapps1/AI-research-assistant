package com.researchassistant.academic.artifact;

import java.util.*;
import java.util.regex.Pattern;

/** Application commands are removed before prompt construction; unknown commands are explicit failures. */
public record GenerationInstructions(String text,List<Request> artifacts) {
    public record Request(String type,String instruction) {}
    public static GenerationInstructions parse(String input) {
        var text=new StringBuilder();var requests=new ArrayList<Request>();
        for(String line:Objects.toString(input,"").split("\\R")) {
            var match=Pattern.compile("^\\s*/([a-zA-Z]+)(?:\\s+(.*))?$").matcher(line);
            if(!match.matches()){text.append(line).append('\n');continue;}
            var definition=CommandDefinitionRegistry.find(match.group(1)).orElseThrow(()->new com.researchassistant.common.error.CodedApiException(
                org.springframework.http.HttpStatus.BAD_REQUEST,"UNKNOWN_GENERATION_COMMAND","This command is not available. Choose a supported command.",
                Map.of("command","/"+match.group(1),"supportedCommands",String.join(",",CommandDefinitionRegistry.ALL_COMMANDS.stream().map(CommandDefinitionRegistry.CommandDefinition::command).toList()),"suggestedCommand","/diagram"),null));
            String command=definition.executionType();
            String instruction=Objects.toString(match.group(2),"").trim();
            if(instruction.isBlank() && command.equals("CHART"))throw new com.researchassistant.common.error.CodedApiException(org.springframework.http.HttpStatus.BAD_REQUEST,"ARTIFACT_INSTRUCTION_REQUIRED","Add numeric values or name a project dataset for the chart.",Map.of("command",definition.command()),null);
            if(instruction.isBlank())instruction=command.equals("CITATION")?"Support the section claims with project sources":"Show the relevant proposed project concepts and activities";
            if(requests.size()>=8)throw new IllegalArgumentException("At most eight artifact commands can be requested at once.");
            requests.add(new Request(command,instruction));
        }
        return new GenerationInstructions(text.toString().trim(),List.copyOf(requests));
    }
}
