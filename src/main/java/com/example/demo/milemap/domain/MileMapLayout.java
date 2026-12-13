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

/** 마일맵의 장식 배치 한 줄. 값은 {@link LandmarkLayout} JSON 문자열로 둔다. */
@Entity
@Table(name = "milemap_layouts")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MileMapLayout {

    /** maps.map_id. 한 마일맵당 한 줄. */
    @Id
    @Column(name = "map_id")
    private Long mapId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String layout;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public MileMapLayout(Long mapId, String layout, Instant now) {
        this.mapId = mapId;
        this.layout = layout;
        this.updatedAt = now;
    }

    public void replace(String layout, Instant now) {
        this.layout = layout;
        this.updatedAt = now;
    }
}
