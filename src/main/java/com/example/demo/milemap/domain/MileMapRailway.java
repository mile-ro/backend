package com.example.demo.milemap.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 마일맵 기찻길 한 줄. 값은 {@link Railway} JSON 문자열로 둔다. */
@Entity
@Table(name = "milemap_railways")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MileMapRailway {

    /** maps.map_id. 한 마일맵당 한 줄. */
    @Id
    @Column(name = "map_id")
    private Long mapId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String railway;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public MileMapRailway(Long mapId, String railway, Instant now) {
        this.mapId = mapId;
        this.railway = railway;
        this.updatedAt = now;
    }

    public void replace(String railway, Instant now) {
        this.railway = railway;
        this.updatedAt = now;
    }
}
