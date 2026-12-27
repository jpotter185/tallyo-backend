package com.tallyo.tallyo_backend.entity;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.*;

@Entity
@Table(name = "teams")
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class Team {
    @EmbeddedId
    private TeamKey teamKey;
    private String name;
    private String abbreviation;
    private String logo;
    private String primaryColor;
    private String alternateColor;
    private String location;
}
