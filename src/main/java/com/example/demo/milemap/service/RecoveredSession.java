package com.example.demo.milemap.service;

import com.example.demo.session.service.IssuedSession;
import java.util.UUID;

/** 관리 링크로 되찾은 결과. 컨트롤러가 issued로 쿠키를 심고, milemapId로 내 마일맵 화면으로 보낸다. */
public record RecoveredSession(UUID milemapId, IssuedSession issued) {
}
