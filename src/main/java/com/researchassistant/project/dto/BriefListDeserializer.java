package com.researchassistant.project.dto;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.*;
import java.io.IOException;
import java.util.*;
/** Accept legacy text from older clients; responses use ordered arrays. */
public class BriefListDeserializer extends JsonDeserializer<List<String>> {
    @Override public List<String> deserialize(JsonParser parser, DeserializationContext context) throws IOException {
        JsonNode node=parser.getCodec().readTree(parser);
        if(node.isTextual()) return Arrays.asList(node.asText().split("\\r?\\n|;"));
        if(!node.isArray()) throw context.weirdStringException(node.toString(),List.class,"Use an array of brief items");
        List<String> values=new ArrayList<>();
        for(JsonNode item:node) {
            if(!item.isTextual()) throw context.weirdStringException(item.toString(),String.class,"Brief items must be text");
            values.add(item.asText());
        }
        return values;
    }
}
