package com.researchassistant.template.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.template.dto.TemplateIntelligence.Profile;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter
public class TemplateProfileConverter implements AttributeConverter<Profile, String> {
    private static final ObjectMapper JSON = new ObjectMapper();
    public String convertToDatabaseColumn(Profile value) {
        if (value == null) return null;
        try { return JSON.writeValueAsString(value); }
        catch (Exception ex) { throw new IllegalArgumentException("Invalid template intelligence profile", ex); }
    }
    public Profile convertToEntityAttribute(String value) {
        if (value == null || value.isBlank()) return null;
        try { return JSON.readValue(value, Profile.class); }
        catch (Exception ex) { throw new IllegalArgumentException("Invalid template intelligence profile", ex); }
    }
}
