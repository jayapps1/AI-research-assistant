package com.researchassistant.project.dto;

import tools.jackson.core.JsonParser;
import tools.jackson.databind.*;
import java.util.*;

/** HTTP uses Jackson 3; retain the same legacy-text compatibility as the internal mapper. */
public class BriefListJackson3Deserializer extends ValueDeserializer<List<String>> {
    @Override public List<String> deserialize(JsonParser parser, DeserializationContext context) {
        JsonNode node=context.readTree(parser);
        if(node.isString())return Arrays.asList(node.asString().split("\\r?\\n|;"));
        if(!node.isArray())throw context.weirdStringException(node.toString(),List.class,"Use an array of brief items");
        var values=new ArrayList<String>();
        for(JsonNode item:node) {
            if(!item.isString())throw context.weirdStringException(item.toString(),String.class,"Brief items must be text");
            values.add(item.asString());
        }
        return values;
    }
}
