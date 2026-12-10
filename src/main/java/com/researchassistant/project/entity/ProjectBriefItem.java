package com.researchassistant.project.entity;
import jakarta.persistence.*;
import lombok.*;
@Embeddable @Getter @Setter @NoArgsConstructor
public class ProjectBriefItem {
    @Column(name="category", nullable=false, length=40) private String category;
    @Column(name="detail_label", length=120) private String label;
    @Column(name="item_value", nullable=false, columnDefinition="TEXT") private String value;
    @Column(name="field_key", length=80) private String fieldKey;
    @Column(name="field_type", length=30) private String fieldType;
    @Column(name="custom_category", length=60) private String customCategory;
    @Column(name="field_status", length=30) private String fieldStatus;
    @Column(name="value_kind", length=10) private String valueKind;
    public ProjectBriefItem(String category,String label,String value) {
        this.category=category; this.label=label; this.value=value;
    }
}
